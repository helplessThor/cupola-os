package com.cupolaos.launcher.unit

import com.cupolaos.launcher.theme.SolarCalc
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SolarCalcTest {
    private fun utcMillis(year: Int, month1Based: Int, day: Int, hour: Int, min: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(year, month1Based - 1, day, hour, min, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun bengaluruNoonIsDayAndMidnightIsNight() {
        // Bengaluru: 12.97 N, 77.59 E (UTC+5:30). 06:30 UTC = 12:00 IST (noon)
        val noonUtc = utcMillis(2026, 6, 21, 6, 30)
        val elevNoon = SolarCalc.solarElevationDeg(noonUtc, 12.97, 77.59)
        assertTrue("Expected high noon elevation, got $elevNoon", elevNoon > 60.0)
        assertTrue(SolarCalc.isDaytime(noonUtc, 12.97, 77.59))

        // 18:30 UTC = 00:00 IST (local midnight)
        val midnightIst = utcMillis(2026, 6, 21, 18, 30)
        val elevMidnight = SolarCalc.solarElevationDeg(midnightIst, 12.97, 77.59)
        assertTrue("Expected negative midnight elevation, got $elevMidnight", elevMidnight < -40.0)
        assertFalse(SolarCalc.isDaytime(midnightIst, 12.97, 77.59))
    }

    @Test
    fun utcMidnightRolloverHandlesPositiveAndNegativeLongitudes() {
        // 23:59 UTC and 00:01 UTC in Tokyo (139.69 E -> ~09:00 JST morning) should both be daytime
        val beforeMidnight = utcMillis(2026, 3, 21, 23, 59)
        val afterMidnight = utcMillis(2026, 3, 22, 0, 1)
        assertTrue(SolarCalc.isDaytime(beforeMidnight, 35.68, 139.69))
        assertTrue(SolarCalc.isDaytime(afterMidnight, 35.68, 139.69))

        // 23:59 UTC and 00:01 UTC in Los Angeles (-118.24 W -> ~16:00 PDT afternoon) should both be daytime
        assertTrue(SolarCalc.isDaytime(beforeMidnight, 34.05, -118.24))
        assertTrue(SolarCalc.isDaytime(afterMidnight, 34.05, -118.24))
    }

    @Test
    fun invalidCoordinatesDefaultSafelyToNightWithoutNaNCrash() {
        val now = utcMillis(2026, 6, 21, 12, 0)
        assertTrue(SolarCalc.solarElevationDeg(now, Double.NaN, 77.0).isNaN())
        assertTrue(SolarCalc.solarElevationDeg(now, 95.0, 77.0).isNaN())
        assertTrue(SolarCalc.solarElevationDeg(now, 12.0, -200.0).isNaN())
        assertFalse(SolarCalc.isDaytime(now, Double.NaN, Double.NaN))
    }

    @Test
    fun polarSummerMidnightSunIsDaytime() {
        // Tromso, Norway (69.65 N, 18.95 E) on June 21 at local midnight (~22:45 UTC)
        val midnightSun = utcMillis(2026, 6, 21, 22, 45)
        assertTrue(SolarCalc.isDaytime(midnightSun, 69.65, 18.95))
    }
}
