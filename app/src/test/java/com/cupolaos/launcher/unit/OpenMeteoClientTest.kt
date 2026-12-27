package com.cupolaos.launcher.unit

import com.cupolaos.launcher.weather.HazardAlert
import com.cupolaos.launcher.weather.OpenMeteoClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoClientTest {
    @Test
    fun roundsCoordinatesTo001DegreeForPrivacy() {
        assertEquals(12.97, OpenMeteoClient.roundCoord(12.9715987), 0.0001)
        assertEquals(77.59, OpenMeteoClient.roundCoord(77.5945627), 0.0001)
        assertEquals(-33.87, OpenMeteoClient.roundCoord(-33.8688), 0.0001)
        assertTrue(OpenMeteoClient.roundCoord(Double.NaN).isNaN())
    }

    @Test
    fun parsesForecastAndAqiAndValidates30MinCache() {
        val forecastJson = """
            {"current":{"temperature_2m":27.4,"relative_humidity_2m":62,"weather_code":1,"wind_speed_10m":14.2}}
        """.trimIndent()
        val aqiJson = """{"current":{"us_aqi":42}}"""

        val now = 1_700_000_000_000L
        val snap = OpenMeteoClient.parseCombined(forecastJson, aqiJson, 12.97, 77.59, now)
        assertNotNull(snap)
        assertEquals(27.4, snap!!.temperatureC, 0.01)
        assertEquals("PARTLY CLOUDY", snap.conditionLabel)
        assertEquals(42, snap.usAqi)
        assertEquals("GOOD", snap.aqiCategory())
        assertEquals(HazardAlert.NONE, snap.hazard)

        // Valid within 30 min & same rounded cell
        assertTrue(OpenMeteoClient.isCacheValid(snap, 12.972, 77.591, now + 29 * 60_000L))
        // Expired at 30 min
        assertFalse(OpenMeteoClient.isCacheValid(snap, 12.972, 77.591, now + 30 * 60_000L))
        // Invalidated if car moved to new 0.01 deg cell
        assertFalse(OpenMeteoClient.isCacheValid(snap, 12.99, 77.59, now + 5 * 60_000L))
    }

    @Test
    fun classifiesHazardsWithCorrectSeverityPriority() {
        assertEquals(HazardAlert.THUNDERSTORM, OpenMeteoClient.classifyHazard(95, 220))
        assertEquals(HazardAlert.HEAVY_RAIN, OpenMeteoClient.classifyHazard(65, 220))
        assertEquals(HazardAlert.FOG, OpenMeteoClient.classifyHazard(45, 220))
        assertEquals(HazardAlert.POOR_AQI, OpenMeteoClient.classifyHazard(0, 180))
        assertEquals(HazardAlert.NONE, OpenMeteoClient.classifyHazard(0, 80))
    }

    @Test
    fun malformedJsonReturnsNullWithoutCrash() {
        assertNull(OpenMeteoClient.parseCombined("{bad json", null, 12.97, 77.59, 0L))
        assertNull(OpenMeteoClient.parseCombined("{}", null, 12.97, 77.59, 0L))
        assertNull(OpenMeteoClient.parseAirQualityJson("{bad"))
    }
}
