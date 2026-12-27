package com.cupolaos.launcher.unit

import com.cupolaos.launcher.telemetry.GeoidModel
import com.cupolaos.launcher.telemetry.HeadingSmoother
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoidAndHeadingTest {
    @Test
    fun indiaWgs84AltitudeConvertsToRealisticPositiveMsl() {
        // Kolkata (22.57 N, 88.36 E): EGM96 geoid undulation is ~ -55m to -60m
        // A raw WGS-84 GPS reading of -42m should convert to ~ +13m to +18m MSL!
        val kolkataMsl = GeoidModel.wgs84ToMslMeters(-42.0, 22.57, 88.36)
        assertTrue("Expected Kolkata MSL ~ +10..+22m, got $kolkataMsl", kolkataMsl in 10.0..22.0)

        // Bengaluru (12.97 N, 77.59 E): EGM96 undulation is ~ -88m to -92m
        val blrUndulation = GeoidModel.geoidUndulationMeters(12.97, 77.59)
        assertTrue("Expected Bengaluru undulation ~ -96..-82m, got $blrUndulation", blrUndulation in -96.0..-82.0)

        // Delhi (28.61 N, 77.21 E): EGM96 undulation is ~ -38m to -48m
        val delhiUndulation = GeoidModel.geoidUndulationMeters(28.61, 77.21)
        assertTrue("Expected Delhi undulation ~ -52..-35m, got $delhiUndulation", delhiUndulation in -52.0..-35.0)
    }

    @Test
    fun geoidHandlesInvalidCoordsSafely() {
        assertEquals(0.0, GeoidModel.geoidUndulationMeters(Double.NaN, 77.0), 0.001)
        assertTrue(GeoidModel.wgs84ToMslMeters(Double.NaN, 22.0, 88.0).isNaN())
    }

    @Test
    fun headingSmootherCrossesNorthWrapCleanlyWithoutJumpingThroughSouth() {
        val smoother = HeadingSmoother(alpha = 0.35f)
        smoother.update(355f)
        val after = smoother.update(5f)
        // Must stay near North (350..360 or 0..10), NEVER jump to ~180 (South)
        assertTrue("Expected heading near 0/360, got $after", after >= 350f || after <= 10f)
    }
}
