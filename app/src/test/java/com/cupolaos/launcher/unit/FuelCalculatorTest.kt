package com.cupolaos.launcher.unit

import com.cupolaos.launcher.data.FuelAlertLevel
import com.cupolaos.launcher.data.FuelCalculator
import com.cupolaos.launcher.data.FuelEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class FuelCalculatorTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun ts(year: Int, month1Based: Int, day: Int): Long {
        val c = Calendar.getInstance(utc)
        c.set(year, month1Based - 1, day, 10, 0, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    @Test
    fun zeroEntriesReturnsHonestEmptyState() {
        val summary = FuelCalculator.computeSummary(
            entries = emptyList(),
            tankCapacityLiters = 45.0,
            gpsDistanceSinceLastFillKm = 12.0,
            nowEpochMillis = ts(2026, 12, 27),
            timeZone = utc
        )
        assertNull(summary.dteKm)
        assertNull(summary.rollingKmPerL)
        assertEquals(0.0, summary.monthlySpend, 0.001)
        assertEquals(0, summary.entryCount)
        assertEquals(FuelAlertLevel.NONE, summary.alertLevel)
    }

    @Test
    fun computesRollingKmPerLMonthlySpendAndLiveGpsDte() {
        val entries = listOf(
            // Prev month (Nov) - should NOT count in Dec monthly spend
            FuelEntry(
                id = 1,
                timestampMs = ts(2026, 11, 20),
                odometerKm = 10_000.0,
                amountPaid = 3000.0,
                pricePerLiter = 100.0,
                isFullTank = true
            ),
            // Dec 5: 450 km / 30 L = 15.0 km/L
            FuelEntry(
                id = 2,
                timestampMs = ts(2026, 12, 5),
                odometerKm = 10_450.0,
                amountPaid = 3000.0,
                pricePerLiter = 100.0,
                isFullTank = true
            ),
            // Dec 20: 510 km / 30 L = 17.0 km/L -> rolling avg = 16.0 km/L
            FuelEntry(
                id = 3,
                timestampMs = ts(2026, 12, 20),
                odometerKm = 10_960.0,
                amountPaid = 3000.0,
                liters = 30.0,
                isFullTank = true
            )
        )

        val summary = FuelCalculator.computeSummary(
            entries = entries,
            tankCapacityLiters = 45.0,
            gpsDistanceSinceLastFillKm = 120.0,
            nowEpochMillis = ts(2026, 12, 27),
            timeZone = utc
        )
        assertNotNull(summary.rollingKmPerL)
        assertEquals(16.0, summary.rollingKmPerL!!, 0.01)
        // 45L * 16 km/L = 720 km - 120 km = 600 km
        assertEquals(600.0, summary.dteKm!!, 0.1)
        assertEquals(6000.0, summary.monthlySpend, 0.01)
        assertEquals(FuelAlertLevel.NORMAL, summary.alertLevel)
    }

    @Test
    fun negativeOdometerDeltaAndZeroLitersAreSafelyIgnored() {
        val entries = listOf(
            FuelEntry(id = 1, timestampMs = ts(2026, 12, 1), odometerKm = 20_000.0, amountPaid = 2000.0, liters = 20.0, isFullTank = true),
            // Corrupt negative odometer delta
            FuelEntry(id = 2, timestampMs = ts(2026, 12, 10), odometerKm = 19_500.0, amountPaid = 2000.0, liters = 20.0, isFullTank = true),
            // Zero liters
            FuelEntry(id = 3, timestampMs = ts(2026, 12, 15), odometerKm = 20_200.0, amountPaid = 0.0, liters = 0.0, isFullTank = true)
        )
        val summary = FuelCalculator.computeSummary(
            entries = entries,
            tankCapacityLiters = 40.0,
            gpsDistanceSinceLastFillKm = 0.0,
            nowEpochMillis = ts(2026, 12, 20),
            timeZone = utc
        )
        assertNull(summary.rollingKmPerL)
        assertNull(summary.dteKm)
        assertEquals(4000.0, summary.monthlySpend, 0.01)
    }

    @Test
    fun dteAlertThresholdsTriggerAmberUnder60AndRedUnder30() {
        val entries = listOf(
            FuelEntry(
                id = 1,
                timestampMs = ts(2026, 12, 10),
                tripDeltaKm = 300.0,
                amountPaid = 2000.0,
                liters = 20.0, // 15.0 km/L
                isFullTank = true
            )
        )
        // Base full-tank range = 40L * 15 km/L = 600 km
        val amber = FuelCalculator.computeSummary(entries, 40.0, 550.0, ts(2026, 12, 12), utc)
        assertEquals(50.0, amber.dteKm!!, 0.1)
        assertEquals(FuelAlertLevel.AMBER, amber.alertLevel)

        val red = FuelCalculator.computeSummary(entries, 40.0, 580.0, ts(2026, 12, 12), utc)
        assertEquals(20.0, red.dteKm!!, 0.1)
        assertEquals(FuelAlertLevel.RED, red.alertLevel)

        val empty = FuelCalculator.computeSummary(entries, 40.0, 999.0, ts(2026, 12, 12), utc)
        assertEquals(0.0, empty.dteKm!!, 0.1)
        assertEquals(FuelAlertLevel.RED, empty.alertLevel)
    }
}
