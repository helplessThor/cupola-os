package com.cupolaos.launcher.weather

enum class HazardAlert(val bannerText: String, val isSevere: Boolean) {
    NONE("", false),
    POOR_AQI("HAZARD: POOR AQI", true),
    FOG("HAZARD: DENSE FOG", false),
    HEAVY_RAIN("HAZARD: HEAVY RAIN", true),
    THUNDERSTORM("HAZARD: THUNDERSTORM", true)
}

data class WeatherSnapshot(
    val temperatureC: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val windKmh: Double,
    val humidityPct: Int?,
    val usAqi: Int?,
    val hazard: HazardAlert,
    val roundedLat: Double,
    val roundedLon: Double,
    val fetchedAtMs: Long
) {
    fun aqiCategory(): String = when {
        usAqi == null -> "--"
        usAqi <= 50 -> "GOOD"
        usAqi <= 100 -> "MOD"
        usAqi <= 150 -> "SENS"
        else -> "POOR"
    }
}
