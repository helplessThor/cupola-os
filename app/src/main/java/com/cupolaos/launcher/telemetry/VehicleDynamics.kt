package com.cupolaos.launcher.telemetry

data class BrakingState(
    val isBraking: Boolean = false,
    val intensity: Float = 0f
)

/**
 * Pure-Kotlin longitudinal deceleration detector for driving brake-light telemetry.
 * Uses a fast, low-lag EMA on raw Doppler GPS speed (bypassing heavy display-Kalman damping)
 * so everyday city & highway braking triggers reliably with zero false flicker.
 */
class BrakingDetector {
    private var smoothedSpeedKmh: Float? = null
    private var prevTimestampMs: Long? = null
    private var lastBrakeTriggerMs: Long = Long.MIN_VALUE
    private var lastIntensity: Float = 0f

    fun update(rawSpeedKmh: Float, timestampMs: Long): BrakingState {
        if (!rawSpeedKmh.isFinite() || rawSpeedKmh < 0f || timestampMs <= 0L) {
            return BrakingState(false, 0f)
        }

        val prevKmh = smoothedSpeedKmh
        val prevTs = prevTimestampMs
        val currentKmh = if (prevKmh == null) {
            rawSpeedKmh
        } else {
            prevKmh * (1f - EMA_ALPHA) + rawSpeedKmh * EMA_ALPHA
        }
        smoothedSpeedKmh = currentKmh
        prevTimestampMs = timestampMs

        if (prevKmh == null || prevTs == null) {
            return BrakingState(false, 0f)
        }

        val dtSec = (timestampMs - prevTs) / 1000f
        if (dtSec < MIN_DT_SEC || dtSec > MAX_DT_SEC) {
            if (lastBrakeTriggerMs != Long.MIN_VALUE && (timestampMs - lastBrakeTriggerMs) in 0L..LATCH_MS) {
                return BrakingState(lastIntensity > 0f, lastIntensity)
            }
            lastIntensity = 0f
            return BrakingState(false, 0f)
        }

        val accelMps2 = ((currentKmh - prevKmh) / 3.6f) / dtSec
        val wasRecentlyBraking = lastBrakeTriggerMs != Long.MIN_VALUE && (timestampMs - lastBrakeTriggerMs) in 0L..LATCH_MS

        // Trigger on normal city/highway braking (<= -0.85 m/s^2) from moving speed,
        // or sustain braking while continuing to slow down to a stop (<= -0.55 m/s^2).
        if ((prevKmh >= MIN_MOVING_KMH && accelMps2 <= BRAKE_THRESHOLD_MPS2) ||
            (wasRecentlyBraking && accelMps2 <= SUSTAIN_THRESHOLD_MPS2)
        ) {
            val norm = (((-accelMps2) - 0.85f) / 2.15f).coerceIn(0f, 1f)
            lastIntensity = 0.50f + norm * 0.50f
            lastBrakeTriggerMs = timestampMs
            return BrakingState(true, lastIntensity)
        }

        // Release immediately on positive acceleration
        if (accelMps2 >= RELEASE_ACCEL_MPS2) {
            lastBrakeTriggerMs = Long.MIN_VALUE
            lastIntensity = 0f
            return BrakingState(false, 0f)
        }

        // Hold brief latch while braking or coming to a stop
        val elapsed = timestampMs - lastBrakeTriggerMs
        if (lastBrakeTriggerMs != Long.MIN_VALUE && elapsed in 0L..LATCH_MS) {
            val decay = (1f - (elapsed.toFloat() / LATCH_MS) * 0.25f).coerceIn(0.50f, 1f)
            return BrakingState(true, (lastIntensity * decay).coerceIn(0.50f, 1f))
        }

        lastIntensity = 0f
        return BrakingState(false, 0f)
    }

    fun reset() {
        smoothedSpeedKmh = null
        prevTimestampMs = null
        lastBrakeTriggerMs = Long.MIN_VALUE
        lastIntensity = 0f
    }

    companion object {
        private const val EMA_ALPHA = 0.75f
        private const val MIN_DT_SEC = 0.2f
        private const val MAX_DT_SEC = 5.0f
        private const val MIN_MOVING_KMH = 5.0f
        private const val BRAKE_THRESHOLD_MPS2 = -0.85f
        private const val SUSTAIN_THRESHOLD_MPS2 = -0.55f
        private const val RELEASE_ACCEL_MPS2 = 0.35f
        private const val LATCH_MS = 1_800L
    }
}

enum class HealthSeverity { AMBER, RED }

enum class HealthKind { OVERHEAT, LOW_BATTERY, HIGH_VOLTAGE, DTC_FAULT }

data class VehicleHealthAlert(
    val kind: HealthKind,
    val severity: HealthSeverity,
    val valueC: Int? = null,
    val voltageV: Float? = null,
    val dtcCount: Int = 0
)

object VehicleDynamics {
    private const val COOLANT_OVERHEAT_C = 102
    private const val BATTERY_LOW_V = 11.8f
    private const val BATTERY_HIGH_V = 15.0f
    private const val ROAD_SPEED_SCALE = 0.085f

    /**
     * Evaluates live OBD-II telemetry into a prioritized engine-bay diagnostic alert.
     * Returns null when OBD-II is disabled, disconnected, or all parameters are healthy.
     */
    fun evaluateHealth(
        obdEnabled: Boolean,
        obdConnected: Boolean,
        voltageV: Float?,
        coolantTempC: Int?,
        dtcCount: Int
    ): VehicleHealthAlert? {
        if (!obdEnabled || !obdConnected) return null

        if (coolantTempC != null && coolantTempC >= COOLANT_OVERHEAT_C) {
            return VehicleHealthAlert(
                kind = HealthKind.OVERHEAT,
                severity = HealthSeverity.RED,
                valueC = coolantTempC
            )
        }
        if (voltageV != null && voltageV.isFinite() && voltageV < BATTERY_LOW_V) {
            return VehicleHealthAlert(
                kind = HealthKind.LOW_BATTERY,
                severity = HealthSeverity.RED,
                voltageV = voltageV
            )
        }
        if (voltageV != null && voltageV.isFinite() && voltageV > BATTERY_HIGH_V) {
            return VehicleHealthAlert(
                kind = HealthKind.HIGH_VOLTAGE,
                severity = HealthSeverity.AMBER,
                voltageV = voltageV
            )
        }
        if (dtcCount > 0) {
            return VehicleHealthAlert(
                kind = HealthKind.DTC_FAULT,
                severity = HealthSeverity.AMBER,
                dtcCount = dtcCount
            )
        }
        return null
    }

    /**
     * Advances normalized studio road tick phase in [0, 1) proportional to live vehicle speed.
     * Completely halts below 3 km/h so parked telemetry never drifts.
     */
    fun advanceRoadPhase(currentPhase: Float, speedKmh: Float, dtSec: Float): Float {
        val base = if (currentPhase.isFinite()) currentPhase else 0f
        if (!speedKmh.isFinite() || speedKmh < 3f || !dtSec.isFinite() || dtSec <= 0f) {
            return ((base % 1f) + 1f) % 1f
        }
        val delta = (speedKmh / 3.6f) * dtSec * ROAD_SPEED_SCALE
        val next = base + delta
        return ((next % 1f) + 1f) % 1f
    }
}
