package com.cupolaos.launcher.telemetry

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.WindowManager
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.system.AudioChime
import kotlin.math.abs

data class TelemetryUpdate(
    val hasGpsFix: Boolean,
    val speedKmh: Float?,
    val isBraking: Boolean = false,
    val brakingIntensity: Float = 0f,
    val headingDeg: Float?,
    val altitudeM: Float?,
    val inclinePct: Float?,
    val lat: Double?,
    val lon: Double?,
    val tripStep: TripStepResult,
    val isOverspeed: Boolean,
    val deltaDistanceKm: Double
)

/**
 * Manages LocationManager updates (GPS + Network fallback), Kalman speed filtering,
 * live SensorManager compass heading (when stationary) + GPS bearing (when driving),
 * accurate MSL altitude via Android 14+ MSL / offline EGM96 GeoidModel, driving-gated incline %,
 * auto-trip recording, SDVC volume stepping, and overspeed alerts.
 */
class TelemetryEngine(
    private val context: Context,
    private val prefs: PrefsStore,
    private val onTelemetry: (TelemetryUpdate) -> Unit,
    private val onTripCompleted: (CompletedTrip?, ParkedPin?) -> Unit,
    private val onHeadingChanged: ((Float) -> Unit)? = null
) : LocationListener, SensorEventListener {

    private val appContext = context.applicationContext
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val kalman = KalmanSpeedFilter()
    private val tripMachine = TripStateMachine()
    private val sdvc = SdvcController()
    private val brakingDetector = BrakingDetector()
    private val compassSmoother = HeadingSmoother(alpha = 0.2f)

    // Pre-allocated sensor arrays (zero allocations in onSensorChanged)
    private val rotMatrix = FloatArray(9)
    private val remappedRotMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false

    private var active = false
    private var lastFilteredKmh = 0f
    private var lastGpsFixElapsedMs = 0L
    private var lastEmittedCompassDeg: Float? = null
    private var lastCompassEmitMs = 0L
    private var lastGpsBearingDeg: Float? = null

    private var smoothedAltM: Double? = null
    private var refInclineAltM: Double? = null
    private var refInclineLat: Double? = null
    private var refInclineLon: Double? = null
    private var smoothedInclinePct: Float? = null
    private var lastTripDistKm = 0.0

    fun start() {
        if (active) return
        sdvc.enabled = prefs.sdvcEnabled
        sdvc.band1SpeedKmh = prefs.sdvcBand1Kmh
        sdvc.band2SpeedKmh = prefs.sdvcBand2Kmh
        active = true

        startCompassSensor()
        startLocationUpdates()
    }

    fun stop() {
        if (!active) return
        active = false
        brakingDetector.reset()
        try {
            locationManager?.removeUpdates(this)
        } catch (_: Exception) {
        }
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Exception) {
        }
    }

    fun refreshSettings() {
        sdvc.enabled = prefs.sdvcEnabled
        sdvc.band1SpeedKmh = prefs.sdvcBand1Kmh
        sdvc.band2SpeedKmh = prefs.sdvcBand2Kmh
    }

    fun forceCloseTrip() {
        val (trip, pin) = tripMachine.forceClose(System.currentTimeMillis())
        lastTripDistKm = 0.0
        if (trip != null || pin != null) {
            onTripCompleted(trip, pin)
        }
    }

    fun resetSprintBests() {
        tripMachine.resetSprintBests()
    }

    private fun startLocationUpdates() {
        val lm = locationManager ?: return
        val hasFine = appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = appContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        try {
            if (hasFine && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
            }
        } catch (_: Exception) {
        }
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5_000L, 10f, this, Looper.getMainLooper())
            }
        } catch (_: Exception) {
        }
    }

    private fun startCompassSensor() {
        val sm = sensorManager ?: return
        try {
            val rotVec = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            if (rotVec != null) {
                sm.registerListener(this, rotVec, SensorManager.SENSOR_DELAY_UI)
                return
            }
            val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (accel != null && mag != null) {
                sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
                sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_UI)
            }
        } catch (_: Exception) {
            // Head unit without magnetometer hardware — gracefully skip
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        // When driving >= 5 km/h, GPS course-over-ground takes priority over magnetic sensor
        if (lastFilteredKmh >= 5f) return

        val computed = when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                true
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, accelValues, 0, 3)
                hasAccel = true
                hasMag && SensorManager.getRotationMatrix(rotMatrix, null, accelValues, magValues)
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magValues, 0, 3)
                hasMag = true
                hasAccel && SensorManager.getRotationMatrix(rotMatrix, null, accelValues, magValues)
            }
            else -> false
        }
        if (!computed) return

        val rotation = getDisplayRotation()
        when (rotation) {
            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, remappedRotMatrix)
            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, remappedRotMatrix)
            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, remappedRotMatrix)
            else -> System.arraycopy(rotMatrix, 0, remappedRotMatrix, 0, 9)
        }

        SensorManager.getOrientation(remappedRotMatrix, orientationAngles)
        val rawDeg = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()
        val smoothed = compassSmoother.update(rawDeg)

        val now = System.currentTimeMillis()
        val prev = lastEmittedCompassDeg
        val delta = if (prev == null) 999f else {
            val d = abs(smoothed - prev)
            minOf(d, 360f - d)
        }
        if (now - lastCompassEmitMs >= 200L && delta >= 1.5f) {
            lastCompassEmitMs = now
            lastEmittedCompassDeg = smoothed
            onHeadingChanged?.invoke(smoothed)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onLocationChanged(location: Location) {
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val isGps = location.provider == LocationManager.GPS_PROVIDER
        if (isGps) {
            lastGpsFixElapsedMs = nowElapsedMs
        } else if (!location.hasSpeed() && lastGpsFixElapsedMs > 0L && (nowElapsedMs - lastGpsFixElapsedMs) <= 10_000L) {
            // Never let coarse NETWORK_PROVIDER pings inject fake 0 km/h into speed or braking while GPS is active
            return
        }

        val hasDopplerSpeed = location.hasSpeed()
        val rawKmh = if (hasDopplerSpeed) location.speed * 3.6f else 0f
        val acc = if (location.hasAccuracy()) location.accuracy else 25f
        val filteredKmh = if (isGps || hasDopplerSpeed) kalman.update(rawKmh, acc) else lastFilteredKmh
        lastFilteredKmh = filteredKmh

        prefs.lastLat = location.latitude
        prefs.lastLon = location.longitude

        // Heading: GPS bearing when moving >= 5 km/h; otherwise live magnetic compass or last GPS bearing
        if (location.hasBearing() && filteredKmh >= 5f) {
            lastGpsBearingDeg = location.bearing
        }
        val heading = when {
            filteredKmh >= 5f && location.hasBearing() -> location.bearing
            lastEmittedCompassDeg != null -> lastEmittedCompassDeg
            else -> lastGpsBearingDeg
        }

        // MSL Altitude: only accept GPS_PROVIDER fixes with decent accuracy (<= 35m) to prevent indoor jumps
        val mslAlt = extractStableMslAltitude(location, acc)
        val incline = computeDrivingInclinePct(location.latitude, location.longitude, mslAlt, filteredKmh, acc)

        val sampleTs = if (location.time > 0L) location.time else System.currentTimeMillis()
        val braking = if (isGps || hasDopplerSpeed) {
            brakingDetector.update(if (hasDopplerSpeed) rawKmh else filteredKmh, nowElapsedMs)
        } else {
            BrakingState(false, 0f)
        }

        val step = tripMachine.onSample(
            TripSample(
                timestampMs = sampleTs,
                lat = location.latitude,
                lon = location.longitude,
                speedKmh = filteredKmh,
                accuracyM = acc,
                altitudeM = mslAlt
            )
        )

        val deltaDist = (step.distanceKm - lastTripDistKm).coerceAtLeast(0.0)
        lastTripDistKm = if (step.isRecording) step.distanceKm else 0.0

        if (step.completedTrip != null || step.parkedPin != null) {
            onTripCompleted(step.completedTrip, step.parkedPin)
        }

        applySdvc(filteredKmh)

        val limit = prefs.overspeedLimitKmh
        val overspeed = limit > 0 && filteredKmh >= limit.toFloat()
        if (overspeed && prefs.overspeedChimeEnabled) {
            AudioChime.playOverspeedChime(appContext)
        }

        onTelemetry(
            TelemetryUpdate(
                hasGpsFix = true,
                speedKmh = filteredKmh,
                isBraking = braking.isBraking,
                brakingIntensity = braking.intensity,
                headingDeg = heading,
                altitudeM = mslAlt?.toFloat(),
                inclinePct = incline,
                lat = location.latitude,
                lon = location.longitude,
                tripStep = step,
                isOverspeed = overspeed,
                deltaDistanceKm = deltaDist
            )
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    private fun extractStableMslAltitude(location: Location, accuracyM: Float): Double? {
        if (location.provider != LocationManager.GPS_PROVIDER) return smoothedAltM
        if (!location.hasAltitude() || accuracyM > 35f) return smoothedAltM

        val rawMsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && location.hasMslAltitude()) {
            location.mslAltitudeMeters
        } else {
            GeoidModel.wgs84ToMslMeters(location.altitude, location.latitude, location.longitude)
        }
        if (!rawMsl.isFinite() || rawMsl < -500.0 || rawMsl > 9000.0) return smoothedAltM

        val prev = smoothedAltM
        if (prev == null) {
            smoothedAltM = rawMsl
        } else if (abs(rawMsl - prev) <= 25.0) {
            // Smooth out indoor/multipath vertical jitter
            smoothedAltM = prev * 0.80 + rawMsl * 0.20
        }
        return smoothedAltM
    }

    private fun computeDrivingInclinePct(
        lat: Double,
        lon: Double,
        altM: Double?,
        speedKmh: Float,
        accuracyM: Float
    ): Float? {
        // Clear incline when stationary/indoors so GPS drift never shows bogus grades
        if (speedKmh < 5f) {
            smoothedInclinePct = null
            refInclineAltM = altM
            refInclineLat = lat
            refInclineLon = lon
            return null
        }
        if (speedKmh < 15f || accuracyM > 25f || altM == null || !altM.isFinite()) {
            return smoothedInclinePct
        }

        val prevAlt = refInclineAltM
        val pLat = refInclineLat
        val pLon = refInclineLon
        if (prevAlt != null && pLat != null && pLon != null) {
            val horizM = TripStateMachine.haversineKm(pLat, pLon, lat, lon) * 1000.0
            if (horizM >= 40.0) {
                val pct = (((altM - prevAlt) / horizM) * 100.0).toFloat().coerceIn(-20f, 20f)
                smoothedInclinePct = smoothedInclinePct?.let { it * 0.70f + pct * 0.30f } ?: pct
                refInclineAltM = altM
                refInclineLat = lat
                refInclineLon = lon
            }
        } else {
            refInclineAltM = altM
            refInclineLat = lat
            refInclineLon = lon
        }
        return smoothedInclinePct
    }

    private fun getDisplayRotation(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: Surface.ROTATION_0
            } else {
                @Suppress("DEPRECATION")
                (appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation ?: Surface.ROTATION_0
            }
        } catch (_: Exception) {
            Surface.ROTATION_0
        }
    }

    private fun applySdvc(speedKmh: Float) {
        val am = audioManager ?: return
        try {
            if (am.mode != AudioManager.MODE_NORMAL) return
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = sdvc.computeTargetVolume(speedKmh, cur, max)
            if (target != null) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        } catch (_: Exception) {
        }
    }
}
