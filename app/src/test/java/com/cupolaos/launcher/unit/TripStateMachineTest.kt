package com.cupolaos.launcher.unit

import com.cupolaos.launcher.telemetry.TripSample
import com.cupolaos.launcher.telemetry.TripStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripStateMachineTest {
    @Test
    fun autoStartsAbove5KmhAccumulatesDistanceAndClosesAfter180sStationary() {
        val sm = TripStateMachine()
        val t0 = 1_700_000_000_000L

        // Stationary does not start trip
        val r0 = sm.onSample(TripSample(t0, 12.9700, 77.5900, 0f))
        assertFalse(r0.isRecording)

        // Move > 5 km/h starts trip
        val r1 = sm.onSample(TripSample(t0 + 1_000, 12.9700, 77.5900, 30f))
        assertTrue(r1.isRecording)

        // Move ~1.11 km north in 60s (~66 km/h)
        val r2 = sm.onSample(TripSample(t0 + 61_000, 12.9800, 77.5900, 66f))
        assertTrue(r2.isRecording)
        assertTrue("Expected ~1.11 km, got ${r2.distanceKm}", r2.distanceKm in 1.0..1.2)

        // GPS teleport spike (1000 km in 1s) must be rejected
        val rSpike = sm.onSample(TripSample(t0 + 62_000, 22.0000, 77.5900, 60f))
        assertTrue("Teleport spike should be rejected", rSpike.distanceKm < 1.3)

        // Stop for 179s -> still recording
        sm.onSample(TripSample(t0 + 63_000, 12.9800, 77.5900, 0f))
        val rWait = sm.onSample(TripSample(t0 + 63_000 + 179_000, 12.9800, 77.5900, 0f))
        assertTrue(rWait.isRecording)
        assertNull(rWait.completedTrip)

        // At 180s stationary -> closes trip & records parked pin
        val rClose = sm.onSample(TripSample(t0 + 63_000 + 180_000, 12.9800, 77.5900, 0f))
        assertFalse(rClose.isRecording)
        assertNotNull(rClose.completedTrip)
        assertNotNull(rClose.parkedPin)
        assertEquals(66f, rClose.completedTrip!!.maxSpeedKmh, 0.1f)
        assertEquals(12.9800, rClose.parkedPin!!.lat, 0.0001)
    }

    @Test
    fun forceCloseOnShutdownSavesTripAndParkedPin() {
        val sm = TripStateMachine()
        val t0 = 1_700_000_000_000L
        sm.onSample(TripSample(t0, 12.9700, 77.5900, 40f))
        sm.onSample(TripSample(t0 + 20_000, 12.9750, 77.5900, 50f))

        val (trip, pin) = sm.forceClose(t0 + 25_000)
        assertNotNull(trip)
        assertNotNull(pin)
        assertEquals(25L, trip!!.durationSec)
    }

    @Test
    fun sprintTimerAutoArmsAndMeasures0to60And0to100() {
        val sm = TripStateMachine()
        val t0 = 1_700_000_000_000L

        // Stationary for 2s arms sprint timer
        sm.onSample(TripSample(t0, 12.97, 77.59, 0f))
        val armedRes = sm.onSample(TripSample(t0 + 2_500, 12.97, 77.59, 0f))
        assertTrue(armedRes.sprintState.armed)

        // Launch at t0 + 3000ms
        val launch = sm.onSample(TripSample(t0 + 3_000, 12.97, 77.59, 10f))
        assertTrue(launch.sprintState.running)

        // Hit 60 km/h at +4.0s
        val at60 = sm.onSample(TripSample(t0 + 7_000, 12.971, 77.59, 60f))
        assertNotNull(at60.sprintState.last0to60Sec)
        assertEquals(4.0f, at60.sprintState.last0to60Sec!!, 0.05f)

        // Hit 100 km/h at +9.0s
        val at100 = sm.onSample(TripSample(t0 + 12_000, 12.973, 77.59, 100f))
        assertNotNull(at100.sprintState.last0to100Sec)
        assertEquals(9.0f, at100.sprintState.last0to100Sec!!, 0.05f)
        assertFalse(at100.sprintState.running)
    }
}
