package com.cupolaos.launcher.data

import java.util.Calendar
import java.util.TimeZone

data class FuelEntry(
    val id: Long = 0L,
    val timestampMs: Long,
    val odometerKm: Double? = null,
    val tripDeltaKm: Double? = null,
    val amountPaid: Double,
    val pricePerLiter: Double? = null,
    val liters: Double? = null,
    val isFullTank: Boolean = true
) {
    fun resolvedLiters(): Double? {
        if (liters != null && liters.isFinite() && liters > 0.0) return liters
        if (pricePerLiter != null && pricePerLiter.isFinite() && pricePerLiter > 0.0 &&
            amountPaid.isFinite() && amountPaid > 0.0
        ) {
            return amountPaid / pricePerLiter
        }
        return null
    }
}

enum class FuelAlertLevel {
    NONE,
    NORMAL,
    AMBER,
    RED
}

data class FuelSummary(
    val dteKm: Double?,
    val rollingKmPerL: Double?,
    val monthlySpend: Double,
    val entryCount: Int,
    val alertLevel: FuelAlertLevel
)

/**
 * Pure fuel economy, monthly spend, and GPS-decremented Distance-To-Empty (DTE) engine.
 */
object FuelCalculator {
    const val AMBER_THRESHOLD_KM = 60.0
    const val RED_THRESHOLD_KM = 30.0
    private const val MAX_ROLLING_INTERVALS = 5

    fun computeSummary(
        entries: List<FuelEntry>,
        tankCapacityLiters: Double,
        gpsDistanceSinceLastFillKm: Double,
        nowEpochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): FuelSummary {
        if (entries.isEmpty()) {
            return FuelSummary(
                dteKm = null,
                rollingKmPerL = null,
                monthlySpend = 0.0,
                entryCount = 0,
                alertLevel = FuelAlertLevel.NONE
            )
        }

        val sorted = entries.sortedBy { it.timestampMs }
        val safeTank = if (tankCapacityLiters.isFinite() && tankCapacityLiters > 0.0) tankCapacityLiters else 45.0
        val safeGpsDelta = if (gpsDistanceSinceLastFillKm.isFinite() && gpsDistanceSinceLastFillKm > 0.0) {
            gpsDistanceSinceLastFillKm
        } else {
            0.0
        }

        // 1. Current calendar month spend
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowEpochMillis }
        val curYear = nowCal.get(Calendar.YEAR)
        val curMonth = nowCal.get(Calendar.MONTH)
        val entryCal = Calendar.getInstance(timeZone)
        var monthlySpend = 0.0
        for (e in sorted) {
            if (e.amountPaid.isFinite() && e.amountPaid > 0.0) {
                entryCal.timeInMillis = e.timestampMs
                if (entryCal.get(Calendar.YEAR) == curYear && entryCal.get(Calendar.MONTH) == curMonth) {
                    monthlySpend += e.amountPaid
                }
            }
        }

        // 2. Rolling km/L from valid intervals (prefer full-tank spans; fallback to tripDelta or odo delta)
        val intervalKmPerL = mutableListOf<Double>()

        // Full-tank-to-full-tank accumulation
        var lastFullOdo: Double? = null
        var accumulatedLiters = 0.0
        var accumulatedTripDelta = 0.0

        for (i in sorted.indices) {
            val e = sorted[i]
            val l = e.resolvedLiters()

            // Direct trip-delta on a single full tank or standalone fill
            if (e.tripDeltaKm != null && e.tripDeltaKm.isFinite() && e.tripDeltaKm > 0.0) {
                accumulatedTripDelta += e.tripDeltaKm
            }

            if (l != null && l > 0.0) {
                if (lastFullOdo != null) {
                    accumulatedLiters += l
                    if (e.isFullTank) {
                        val odoDelta = if (e.odometerKm != null && e.odometerKm.isFinite()) {
                            e.odometerKm - lastFullOdo
                        } else {
                            Double.NaN
                        }
                        val dist = when {
                            odoDelta.isFinite() && odoDelta > 0.0 -> odoDelta
                            accumulatedTripDelta > 0.0 -> accumulatedTripDelta
                            else -> 0.0
                        }
                        if (dist > 0.0 && accumulatedLiters > 0.0) {
                            val kpl = dist / accumulatedLiters
                            if (kpl in 1.0..100.0) {
                                intervalKmPerL.add(kpl)
                            }
                        }
                        lastFullOdo = if (e.odometerKm != null && e.odometerKm.isFinite()) e.odometerKm else lastFullOdo
                        accumulatedLiters = 0.0
                        accumulatedTripDelta = 0.0
                    }
                } else {
                    // First entry or no prior full-tank odo yet: can still use explicit tripDeltaKm if present
                    if (e.tripDeltaKm != null && e.tripDeltaKm.isFinite() && e.tripDeltaKm > 0.0) {
                        val kpl = e.tripDeltaKm / l
                        if (kpl in 1.0..100.0) {
                            intervalKmPerL.add(kpl)
                        }
                    }
                    if (e.isFullTank && e.odometerKm != null && e.odometerKm.isFinite()) {
                        lastFullOdo = e.odometerKm
                        accumulatedLiters = 0.0
                        accumulatedTripDelta = 0.0
                    }
                }
            } else if (e.isFullTank && e.odometerKm != null && e.odometerKm.isFinite()) {
                lastFullOdo = e.odometerKm
                accumulatedLiters = 0.0
                accumulatedTripDelta = 0.0
            }
        }

        // Fallback: consecutive positive odometer deltas if full-tank spans yielded nothing
        if (intervalKmPerL.isEmpty() && sorted.size >= 2) {
            for (i in 1 until sorted.size) {
                val prev = sorted[i - 1]
                val curr = sorted[i]
                val l = curr.resolvedLiters() ?: continue
                if (prev.odometerKm != null && curr.odometerKm != null &&
                    prev.odometerKm.isFinite() && curr.odometerKm.isFinite()
                ) {
                    val delta = curr.odometerKm - prev.odometerKm
                    if (delta > 0.0) {
                        val kpl = delta / l
                        if (kpl in 1.0..100.0) intervalKmPerL.add(kpl)
                    }
                }
            }
        }

        val rollingKmPerL = if (intervalKmPerL.isNotEmpty()) {
            intervalKmPerL.takeLast(MAX_ROLLING_INTERVALS).average()
        } else {
            null
        }

        // 3. Live GPS-decremented DTE
        val lastEntry = sorted.last()
        val dteKm = if (rollingKmPerL != null) {
            val baseLiters = if (lastEntry.isFullTank) {
                safeTank
            } else {
                (lastEntry.resolvedLiters() ?: 0.0).coerceIn(0.0, safeTank)
            }
            (baseLiters * rollingKmPerL - safeGpsDelta).coerceAtLeast(0.0)
        } else {
            null
        }

        val alertLevel = when {
            dteKm == null -> FuelAlertLevel.NONE
            dteKm < RED_THRESHOLD_KM -> FuelAlertLevel.RED
            dteKm < AMBER_THRESHOLD_KM -> FuelAlertLevel.AMBER
            else -> FuelAlertLevel.NORMAL
        }

        return FuelSummary(
            dteKm = dteKm,
            rollingKmPerL = rollingKmPerL,
            monthlySpend = monthlySpend,
            entryCount = sorted.size,
            alertLevel = alertLevel
        )
    }
}
