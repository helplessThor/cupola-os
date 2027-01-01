package com.cupolaos.launcher.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleDynamicsTest {

    @Test
    fun brakingDetector_ignoresNaNAndGentleCoasting() {
        val det = BrakingDetector()
        assertFalse(det.update(Float.NaN, 1_000L).isBraking)
        assertFalse(det.update(60f, 1_000L).isBraking)
        // Gentle coast: -1.4 km/h over 1s (~-0.39 m/s^2, well below -0.85 threshold)
        assertFalse(det.update(58.6f, 2_000L).isBraking)
        // Zero dt ignored cleanly
        assertFalse(det.update(40f, 2_000L).isBraking)
    }

    @Test
    fun brakingDetector_triggersOnEverydayAndHardBraking_latchesAndReleasesOnAcceleration() {
        val det = BrakingDetector()
        assertFalse(det.update(50f, 1_000L).isBraking)

        // Everyday city braking: drop 6 km/h in 1s (smoothed ~-1.25 m/s^2)
        val everyday = det.update(44f, 2_000L)
        assertTrue(everyday.isBraking)
        assertTrue("Intensity ${everyday.intensity} out of range", everyday.intensity in 0.50f..1.0f)

        // Harder braking: drop 14 km/h in 1s -> higher intensity
        val hard = det.update(30f, 3_000L)
        assertTrue(hard.isBraking)
        assertTrue("Hard braking (${hard.intensity}) should exceed everyday (${everyday.intensity})", hard.intensity > everyday.intensity)

        // Steady speed 0.8s later -> still latched within 1.8s
        val latched = det.update(30f, 3_800L)
        assertTrue(latched.isBraking)

        // Positive acceleration (+3 km/h in 1s) -> releases immediately
        val released = det.update(33f, 4_800L)
        assertFalse(released.isBraking)
        assertEquals(0f, released.intensity, 0.001f)

        // Reset clears history cleanly
        det.reset()
        assertFalse(det.update(10f, 5_800L).isBraking)
    }

    @Test
    fun evaluateHealth_returnsNullWhenDisabledDisconnectedOrHealthy() {
        assertNull(VehicleDynamics.evaluateHealth(false, true, 11.0f, 115, 3))
        assertNull(VehicleDynamics.evaluateHealth(true, false, 11.0f, 115, 3))
        assertNull(VehicleDynamics.evaluateHealth(true, true, 14.1f, 89, 0))
    }

    @Test
    fun evaluateHealth_prioritizesOverheatLowBatteryHighVoltageAndDtc() {
        val overheat = VehicleDynamics.evaluateHealth(true, true, 11.2f, 106, 2)
        assertNotNull(overheat)
        assertEquals(HealthKind.OVERHEAT, overheat!!.kind)
        assertEquals(HealthSeverity.RED, overheat.severity)
        assertEquals(106, overheat.valueC)

        val lowBatt = VehicleDynamics.evaluateHealth(true, true, 11.4f, 88, 1)
        assertNotNull(lowBatt)
        assertEquals(HealthKind.LOW_BATTERY, lowBatt!!.kind)
        assertEquals(HealthSeverity.RED, lowBatt.severity)

        val highVolt = VehicleDynamics.evaluateHealth(true, true, 15.4f, 88, 1)
        assertNotNull(highVolt)
        assertEquals(HealthKind.HIGH_VOLTAGE, highVolt!!.kind)
        assertEquals(HealthSeverity.AMBER, highVolt.severity)

        val dtc = VehicleDynamics.evaluateHealth(true, true, 14.0f, 88, 2)
        assertNotNull(dtc)
        assertEquals(HealthKind.DTC_FAULT, dtc!!.kind)
        assertEquals(HealthSeverity.AMBER, dtc.severity)
        assertEquals(2, dtc.dtcCount)
    }

    @Test
    fun advanceRoadPhase_haltsWhenStationaryAndWrapsWhileMoving() {
        assertEquals(0.25f, VehicleDynamics.advanceRoadPhase(0.25f, 0f, 0.05f), 0.0001f)
        assertEquals(0.25f, VehicleDynamics.advanceRoadPhase(0.25f, 2.9f, 0.05f), 0.0001f)
        val next = VehicleDynamics.advanceRoadPhase(0.95f, 90f, 0.1f)
        assertTrue("Expected wrapped phase in [0, 1), got $next", next in 0f..0.9999f)
        assertTrue("Expected phase to advance past wrap", next < 0.95f)
    }
}
