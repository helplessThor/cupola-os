package com.cupolaos.launcher.telemetry

/**
 * Speed-Dependent Volume Compensation (SDVC) controller with hysteresis.
 * Off by default; steps media volume up cleanly at configured speed bands without hunting.
 */
class SdvcController(
    var enabled: Boolean = false,
    var band1SpeedKmh: Int = 60,
    var band2SpeedKmh: Int = 90,
    private val hysteresisKmh: Int = 5
) {
    private var currentBoostSteps: Int = 0

    val activeBoostSteps: Int
        get() = if (enabled) currentBoostSteps else 0

    /**
     * Given the current filtered speed, the current system media volume, and max media volume,
     * returns the new target volume if a step change is needed, or null if no change.
     */
    fun computeTargetVolume(speedKmh: Float, currentVolume: Int, maxVolume: Int): Int? {
        if (!enabled || !speedKmh.isFinite() || maxVolume <= 0) {
            if (currentBoostSteps != 0) {
                val restored = (currentVolume - currentBoostSteps).coerceIn(0, maxVolume)
                currentBoostSteps = 0
                return if (restored != currentVolume) restored else null
            }
            return null
        }

        val desiredBoost = when (currentBoostSteps) {
            0 -> when {
                speedKmh >= band2SpeedKmh -> 2
                speedKmh >= band1SpeedKmh -> 1
                else -> 0
            }
            1 -> when {
                speedKmh >= band2SpeedKmh -> 2
                speedKmh < (band1SpeedKmh - hysteresisKmh) -> 0
                else -> 1
            }
            else -> when {
                speedKmh < (band1SpeedKmh - hysteresisKmh) -> 0
                speedKmh < (band2SpeedKmh - hysteresisKmh) -> 1
                else -> 2
            }
        }

        if (desiredBoost == currentBoostSteps) return null

        val delta = desiredBoost - currentBoostSteps
        currentBoostSteps = desiredBoost
        val target = (currentVolume + delta).coerceIn(0, maxVolume)
        return if (target != currentVolume) target else null
    }

    fun reset() {
        currentBoostSteps = 0
    }
}
