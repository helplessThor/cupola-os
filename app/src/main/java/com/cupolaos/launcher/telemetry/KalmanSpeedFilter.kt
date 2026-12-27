package com.cupolaos.launcher.telemetry

/**
 * 1D Kalman speed filter with stationary drift snap and hysteresis.
 * Snaps GPS drift < 3.0 km/h cleanly to 0 km/h and requires > 3.5 km/h to un-snap.
 */
class KalmanSpeedFilter(
    private val processNoiseQ: Float = 0.8f,
    private val baseMeasurementNoiseR: Float = 2.5f,
    private val snapDownThresholdKmh: Float = 3.0f,
    private val unsnapUpThresholdKmh: Float = 3.5f,
    private val maxPlausibleSpeedKmh: Float = 350.0f
) {
    private var estimateKmh: Float = 0f
    private var errorCovarianceP: Float = 10f
    private var initialized: Boolean = false
    private var snappedToZero: Boolean = true

    val currentSpeedKmh: Float
        get() = if (snappedToZero) 0f else estimateKmh

    fun update(rawSpeedKmh: Float, accuracyMeters: Float = 10f): Float {
        if (!rawSpeedKmh.isFinite() || rawSpeedKmh < 0f || rawSpeedKmh > maxPlausibleSpeedKmh) {
            return currentSpeedKmh
        }

        val safeAcc = if (accuracyMeters.isFinite() && accuracyMeters > 0f) {
            accuracyMeters.coerceIn(1f, 100f)
        } else {
            10f
        }
        val measurementNoiseR = baseMeasurementNoiseR * (safeAcc / 10f)

        if (!initialized) {
            estimateKmh = rawSpeedKmh
            errorCovarianceP = measurementNoiseR
            initialized = true
        } else {
            // Predict
            val predictedP = errorCovarianceP + processNoiseQ
            // Update
            val kalmanGain = predictedP / (predictedP + measurementNoiseR)
            estimateKmh += kalmanGain * (rawSpeedKmh - estimateKmh)
            errorCovarianceP = (1f - kalmanGain) * predictedP
        }

        if (estimateKmh < 0f) estimateKmh = 0f

        if (snappedToZero) {
            if (estimateKmh > unsnapUpThresholdKmh) {
                snappedToZero = false
            }
        } else {
            if (estimateKmh < snapDownThresholdKmh) {
                snappedToZero = true
                estimateKmh = 0f
            }
        }

        return currentSpeedKmh
    }

    fun reset() {
        estimateKmh = 0f
        errorCovarianceP = 10f
        initialized = false
        snappedToZero = true
    }
}
