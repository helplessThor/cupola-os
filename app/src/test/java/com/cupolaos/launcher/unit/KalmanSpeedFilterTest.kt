package com.cupolaos.launcher.unit

import com.cupolaos.launcher.telemetry.KalmanSpeedFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KalmanSpeedFilterTest {
    @Test
    fun stationaryDriftUnder3KmhSnapsCleanlyToZero() {
        val filter = KalmanSpeedFilter()
        val driftSamples = listOf(0.4f, 1.2f, 2.1f, 2.8f, 1.7f, 2.9f, 0.9f)
        for (s in driftSamples) {
            assertEquals(0f, filter.update(s, 8f), 0.001f)
        }
    }

    @Test
    fun hysteresisPreventsChatterBetween3And3Point5Kmh() {
        val filter = KalmanSpeedFilter()
        // Starting from snapped zero, 3.2 km/h stays snapped to 0
        repeat(5) {
            assertEquals(0f, filter.update(3.2f, 5f), 0.001f)
        }
        // Moving clearly above 3.5 un-snaps
        var speed = 0f
        repeat(8) { speed = filter.update(10f, 5f) }
        assertTrue("Expected speed > 5 after accelerating, got $speed", speed > 5f)

        // Decelerating below 3.0 snaps back to 0
        repeat(15) { speed = filter.update(1.0f, 5f) }
        assertEquals(0f, speed, 0.001f)
    }

    @Test
    fun handlesNaNInfinityNegativeAndImpossibleSpikes() {
        val filter = KalmanSpeedFilter()
        repeat(10) { filter.update(60f, 5f) }
        val stable = filter.currentSpeedKmh
        assertTrue(stable > 50f)

        assertEquals(stable, filter.update(Float.NaN, 5f), 0.001f)
        assertEquals(stable, filter.update(Float.POSITIVE_INFINITY, 5f), 0.001f)
        assertEquals(stable, filter.update(-15f, 5f), 0.001f)
        assertEquals(stable, filter.update(999f, 5f), 0.001f)
        assertEquals(stable, filter.update(60f, Float.NaN), 1.5f)

        filter.reset()
        assertEquals(0f, filter.currentSpeedKmh, 0.001f)
    }
}
