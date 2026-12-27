package com.cupolaos.launcher.data

import kotlin.math.roundToInt

enum class UnitSystem(val label: String) {
    METRIC("METRIC (KM/H, °C)"),
    IMPERIAL("IMPERIAL (MPH, °F)")
}

/**
 * Pure dual-region unit conversion & locale defaults for Western (US/UK/EU/CA/AU) and Indian drivers.
 */
object UnitFormatter {
    private const val KM_TO_MILES = 0.62137119
    private const val METERS_TO_FEET = 3.2808399
    private const val KM_PER_L_TO_US_MPG = 2.3521458

    private val IMPERIAL_COUNTRIES = setOf("US", "GB", "LR", "MM")
    private val EURO_COUNTRIES = setOf(
        "AT", "BE", "CY", "DE", "EE", "ES", "FI", "FR", "GR", "HR",
        "IE", "IT", "LT", "LU", "LV", "MT", "NL", "PT", "SI", "SK"
    )

    fun defaultUnitSystemForLocale(countryCode: String?): UnitSystem {
        val cc = countryCode?.uppercase()?.trim().orEmpty()
        return if (cc in IMPERIAL_COUNTRIES) UnitSystem.IMPERIAL else UnitSystem.METRIC
    }

    fun defaultCurrencyForLocale(countryCode: String?): String {
        return when (countryCode?.uppercase()?.trim().orEmpty()) {
            "IN" -> "Rs"
            "GB" -> "GBP"
            in EURO_COUNTRIES -> "EUR"
            else -> "$"
        }
    }

    fun kmhToDisplay(kmh: Float, unit: UnitSystem): Float =
        if (unit == UnitSystem.IMPERIAL) (kmh * KM_TO_MILES).toFloat() else kmh

    fun speedUnit(unit: UnitSystem): String =
        if (unit == UnitSystem.IMPERIAL) "MPH" else "KM/H"

    fun kmToDisplay(km: Double, unit: UnitSystem): Double =
        if (unit == UnitSystem.IMPERIAL) km * KM_TO_MILES else km

    fun distUnit(unit: UnitSystem): String =
        if (unit == UnitSystem.IMPERIAL) "MI" else "KM"

    fun metersToAltDisplay(meters: Float, unit: UnitSystem): Int =
        if (unit == UnitSystem.IMPERIAL) (meters * METERS_TO_FEET).roundToInt() else meters.roundToInt()

    fun altUnit(unit: UnitSystem): String =
        if (unit == UnitSystem.IMPERIAL) "FT" else "M"

    fun celsiusToDisplay(celsius: Double, unit: UnitSystem): Int =
        if (unit == UnitSystem.IMPERIAL) (celsius * 9.0 / 5.0 + 32.0).roundToInt() else celsius.roundToInt()

    fun tempUnit(unit: UnitSystem): String =
        if (unit == UnitSystem.IMPERIAL) "°F" else "°C"

    fun kmPerLToDisplay(kmPerL: Double, unit: UnitSystem): Double =
        if (unit == UnitSystem.IMPERIAL) kmPerL * KM_PER_L_TO_US_MPG else kmPerL

    fun fuelEconomyUnit(unit: UnitSystem): String =
        if (unit == UnitSystem.IMPERIAL) "MPG" else "KM/L"
}
