package com.cupolaos.launcher.unit

import com.cupolaos.launcher.data.UnitFormatter
import com.cupolaos.launcher.data.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitFormatterTest {
    @Test
    fun localeDefaultsSupportWesternAndIndianUsers() {
        assertEquals(UnitSystem.IMPERIAL, UnitFormatter.defaultUnitSystemForLocale("US"))
        assertEquals(UnitSystem.IMPERIAL, UnitFormatter.defaultUnitSystemForLocale("GB"))
        assertEquals(UnitSystem.METRIC, UnitFormatter.defaultUnitSystemForLocale("IN"))
        assertEquals(UnitSystem.METRIC, UnitFormatter.defaultUnitSystemForLocale("DE"))
        assertEquals(UnitSystem.METRIC, UnitFormatter.defaultUnitSystemForLocale("CA"))

        assertEquals("$", UnitFormatter.defaultCurrencyForLocale("US"))
        assertEquals("Rs", UnitFormatter.defaultCurrencyForLocale("IN"))
        assertEquals("GBP", UnitFormatter.defaultCurrencyForLocale("GB"))
        assertEquals("EUR", UnitFormatter.defaultCurrencyForLocale("DE"))
    }

    @Test
    fun convertsSpeedDistanceAltitudeTempAndFuelEconomy() {
        // 100 km/h -> 62.14 mph
        assertEquals(62.14f, UnitFormatter.kmhToDisplay(100f, UnitSystem.IMPERIAL), 0.1f)
        assertEquals(100f, UnitFormatter.kmhToDisplay(100f, UnitSystem.METRIC), 0.01f)
        assertEquals("MPH", UnitFormatter.speedUnit(UnitSystem.IMPERIAL))
        assertEquals("KM/H", UnitFormatter.speedUnit(UnitSystem.METRIC))

        // 100 km -> 62.14 mi
        assertEquals(62.14, UnitFormatter.kmToDisplay(100.0, UnitSystem.IMPERIAL), 0.1)
        assertEquals("MI", UnitFormatter.distUnit(UnitSystem.IMPERIAL))

        // 1000 m -> 3281 ft
        assertEquals(3281, UnitFormatter.metersToAltDisplay(1000f, UnitSystem.IMPERIAL))
        assertEquals("FT", UnitFormatter.altUnit(UnitSystem.IMPERIAL))

        // 25 C -> 77 F
        assertEquals(77, UnitFormatter.celsiusToDisplay(25.0, UnitSystem.IMPERIAL))
        assertEquals(25, UnitFormatter.celsiusToDisplay(25.0, UnitSystem.METRIC))

        // 16.0 km/L -> 37.63 US MPG
        assertEquals(37.63, UnitFormatter.kmPerLToDisplay(16.0, UnitSystem.IMPERIAL), 0.1)
        assertEquals("MPG", UnitFormatter.fuelEconomyUnit(UnitSystem.IMPERIAL))
    }
}
