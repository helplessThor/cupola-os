package com.cupolaos.launcher.unit

import com.cupolaos.launcher.telemetry.SdvcController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SdvcControllerTest {
    @Test
    fun disabledByDefaultMakesNoVolumeChanges() {
        val sdvc = SdvcController()
        assertNull(sdvc.computeTargetVolume(120f, 10, 15))
        assertEquals(0, sdvc.activeBoostSteps)
    }

    @Test
    fun stepsSmoothlyWithHysteresisWithoutHunting() {
        val sdvc = SdvcController(enabled = true, band1SpeedKmh = 60, band2SpeedKmh = 90)
        var vol = 8
        val max = 15

        // Below 60 -> no boost
        assertNull(sdvc.computeTargetVolume(58f, vol, max))

        // Cross 60 -> +1
        val v1 = sdvc.computeTargetVolume(61f, vol, max)
        assertEquals(9, v1)
        vol = v1!!

        // Drop slightly to 57 -> hysteresis holds +1 (no hunting!)
        assertNull(sdvc.computeTargetVolume(57f, vol, max))

        // Cross 90 -> +2 total (+1 more)
        val v2 = sdvc.computeTargetVolume(92f, vol, max)
        assertEquals(10, v2)
        vol = v2!!

        // Drop to 87 -> hysteresis holds +2
        assertNull(sdvc.computeTargetVolume(87f, vol, max))

        // Drop to 84 -> steps down to +1
        val v3 = sdvc.computeTargetVolume(84f, vol, max)
        assertEquals(9, v3)
        vol = v3!!

        // Drop to 50 -> steps down to 0
        val v4 = sdvc.computeTargetVolume(50f, vol, max)
        assertEquals(8, v4)
    }
}
