package com.cupolaos.launcher.telemetry

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class TripSample(
    val timestampMs: Long,
    val lat: Double,
    val lon: Double,
    val speedKmh: Float,
    val accuracyM: Float = 10f,
    val altitudeM: Double? = null
)

data class CompletedTrip(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val distanceKm: Double,
    val durationSec: Long,
    val avgSpeedKmh: Float,
    val maxSpeedKmh: Float,
    val endLat: Double?,
    val endLon: Double?
)

data class ParkedPin(
    val lat: Double,
    val lon: Double,
    val timestampMs: Long
)

data class SprintState(
    val armed: Boolean = false,
    val running: Boolean = false,
    val last0to60Sec: Float? = null,
    val last0to100Sec: Float? = null,
    val best0to60Sec: Float? = null,
    val best0to100Sec: Float? = null
)

data class TripStepResult(
    val isRecording: Boolean,
    val distanceKm: Double,
    val durationSec: Long,
    val stationarySec: Long,
    val sprintState: SprintState,
    val completedTrip: CompletedTrip? = null,
    val parkedPin: ParkedPin? = null
)

/**
 * Auto-trip state machine + auto-arming 0-60 / 0-100 km/h sprint timer.
 */
class TripStateMachine(
    private val startSpeedKmh: Float = 5.0f,
    private val stationaryCloseMs: Long = 180_000L,
    private val minTripDistanceKm: Double = 0.05,
    private val minTripDurationSec: Long = 10L
) {
    private var recording = false
    private var tripStartMs = 0L
    private var lastSampleMs = 0L
    private var lastValidLat: Double? = null
    private var lastValidLon: Double? = null
    private var lastValidFixMs = 0L
    private var distanceKm = 0.0
    private var maxSpeedKmh = 0f
    private var stationarySinceMs: Long? = null

    // Sprint timer state
    private var zeroSinceMs: Long? = null
    private var sprintArmed = false
    private var sprintRunning = false
    private var sprintLaunchMs = 0L
    private var prevSprintSpeed = 0f
    private var prevSprintMs = 0L
    private var current0to60: Float? = null
    private var current0to100: Float? = null
    private var best0to60: Float? = null
    private var best0to100: Float? = null

    fun onSample(sample: TripSample): TripStepResult {
        val speed = if (sample.speedKmh.isFinite() && sample.speedKmh >= 0f) sample.speedKmh else 0f
        val now = sample.timestampMs
        val validCoords = isValidCoord(sample.lat, sample.lon) &&
            sample.accuracyM.isFinite() && sample.accuracyM <= 100f

        updateSprint(now, speed)

        // Track stationary duration for UI clock swap and trip auto-close
        if (speed <= 0.1f) {
            if (stationarySinceMs == null) stationarySinceMs = now
        } else {
            stationarySinceMs = null
        }

        var completed: CompletedTrip? = null
        var parked: ParkedPin? = null

        if (!recording) {
            if (speed > startSpeedKmh) {
                recording = true
                tripStartMs = now
                lastSampleMs = now
                distanceKm = 0.0
                maxSpeedKmh = speed
                if (validCoords) {
                    lastValidLat = sample.lat
                    lastValidLon = sample.lon
                    lastValidFixMs = now
                }
            }
        } else {
            if (speed > maxSpeedKmh) maxSpeedKmh = speed
            if (validCoords) {
                val prevLat = lastValidLat
                val prevLon = lastValidLon
                if (prevLat != null && prevLon != null && now > lastValidFixMs) {
                    val segKm = haversineKm(prevLat, prevLon, sample.lat, sample.lon)
                    val dtHours = (now - lastValidFixMs) / 3_600_000.0
                    val impliedKmh = if (dtHours > 0.0) segKm / dtHours else 0.0
                    // Filter GPS teleport spikes (> 300 km/h)
                    if (impliedKmh <= 300.0 && segKm >= 0.0) {
                        distanceKm += segKm
                    }
                }
                lastValidLat = sample.lat
                lastValidLon = sample.lon
                lastValidFixMs = now
            }
            lastSampleMs = now

            val statSince = stationarySinceMs
            if (statSince != null && (now - statSince) >= stationaryCloseMs) {
                val closed = closeTripInternal(statSince)
                completed = closed.first
                parked = closed.second
            }
        }

        val stationarySec = stationarySinceMs?.let { ((now - it).coerceAtLeast(0L)) / 1000L } ?: 0L
        val durationSec = if (recording) ((now - tripStartMs).coerceAtLeast(0L)) / 1000L else 0L

        return TripStepResult(
            isRecording = recording,
            distanceKm = distanceKm,
            durationSec = durationSec,
            stationarySec = stationarySec,
            sprintState = currentSprintState(),
            completedTrip = completed,
            parkedPin = parked
        )
    }

    /**
     * Immediately closes any active trip (e.g. ACTION_SHUTDOWN or SCREEN_OFF) and records Last-Parked pin.
     */
    fun forceClose(nowMs: Long): Pair<CompletedTrip?, ParkedPin?> {
        if (!recording) return Pair(null, null)
        return closeTripInternal(nowMs)
    }

    fun resetSprintBests() {
        best0to60 = null
        best0to100 = null
        current0to60 = null
        current0to100 = null
    }

    private fun closeTripInternal(endMs: Long): Pair<CompletedTrip?, ParkedPin?> {
        val safeEnd = endMs.coerceAtLeast(tripStartMs)
        val durationSec = (safeEnd - tripStartMs) / 1000L
        val avgKmh = if (durationSec > 0L) ((distanceKm / (durationSec / 3600.0))).toFloat() else 0f

        val pin = if (lastValidLat != null && lastValidLon != null) {
            ParkedPin(lastValidLat!!, lastValidLon!!, safeEnd)
        } else {
            null
        }

        val trip = if (distanceKm >= minTripDistanceKm || durationSec >= minTripDurationSec) {
            CompletedTrip(
                startTimeMs = tripStartMs,
                endTimeMs = safeEnd,
                distanceKm = distanceKm,
                durationSec = durationSec,
                avgSpeedKmh = avgKmh,
                maxSpeedKmh = maxSpeedKmh,
                endLat = lastValidLat,
                endLon = lastValidLon
            )
        } else {
            null
        }

        recording = false
        distanceKm = 0.0
        maxSpeedKmh = 0f
        return Pair(trip, pin)
    }

    private fun updateSprint(nowMs: Long, speedKmh: Float) {
        if (speedKmh <= 0.1f) {
            if (zeroSinceMs == null) zeroSinceMs = nowMs
            if (sprintRunning) {
                sprintRunning = false
            }
            if ((nowMs - (zeroSinceMs ?: nowMs)) >= 2_000L) {
                sprintArmed = true
            }
        } else {
            zeroSinceMs = null
            if (sprintArmed && !sprintRunning && speedKmh > 3.0f) {
                sprintArmed = false
                sprintRunning = true
                sprintLaunchMs = nowMs
                current0to60 = null
                current0to100 = null
            } else if (sprintRunning) {
                if (current0to60 == null && speedKmh >= 60.0f) {
                    val t = interpolateCrossingSec(prevSprintMs, prevSprintSpeed, nowMs, speedKmh, 60.0f, sprintLaunchMs)
                    current0to60 = t
                    if (best0to60 == null || t < best0to60!!) best0to60 = t
                }
                if (current0to100 == null && speedKmh >= 100.0f) {
                    val t = interpolateCrossingSec(prevSprintMs, prevSprintSpeed, nowMs, speedKmh, 100.0f, sprintLaunchMs)
                    current0to100 = t
                    if (best0to100 == null || t < best0to100!!) best0to100 = t
                    sprintRunning = false
                }
            }
        }
        prevSprintSpeed = speedKmh
        prevSprintMs = nowMs
    }

    private fun interpolateCrossingSec(
        t1: Long,
        v1: Float,
        t2: Long,
        v2: Float,
        targetV: Float,
        launchMs: Long
    ): Float {
        val crossMs = if (v2 > v1 && t2 > t1 && v1 < targetV) {
            val frac = ((targetV - v1) / (v2 - v1)).coerceIn(0f, 1f)
            t1 + ((t2 - t1) * frac).toLong()
        } else {
            t2
        }
        return ((crossMs - launchMs).coerceAtLeast(0L)) / 1000f
    }

    private fun currentSprintState() = SprintState(
        armed = sprintArmed,
        running = sprintRunning,
        last0to60Sec = current0to60,
        last0to100Sec = current0to100,
        best0to60Sec = best0to60,
        best0to100Sec = best0to100
    )

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0

        fun isValidCoord(lat: Double, lon: Double): Boolean {
            return lat.isFinite() && lon.isFinite() &&
                lat in -90.0..90.0 && lon in -180.0..180.0 &&
                !(lat == 0.0 && lon == 0.0)
        }

        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2.0).let { it * it } +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2.0).let { it * it }
            val c = 2.0 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1.0 - a).coerceIn(0.0, 1.0)))
            return EARTH_RADIUS_KM * c
        }
    }
}
