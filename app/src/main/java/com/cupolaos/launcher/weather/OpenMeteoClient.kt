package com.cupolaos.launcher.weather

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/**
 * Pure HttpURLConnection + org.json Open-Meteo weather & AQI client.
 * Zero API key, 0.01 deg coordinate rounding (~1.1 km), 30-minute cache validity.
 */
object OpenMeteoClient {
    const val CACHE_TTL_MS = 30L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000

    fun roundCoord(deg: Double): Double {
        if (!deg.isFinite()) return Double.NaN
        return round(deg * 100.0) / 100.0
    }

    fun isCacheValid(cached: WeatherSnapshot?, lat: Double, lon: Double, nowMs: Long): Boolean {
        if (cached == null) return false
        val rLat = roundCoord(lat)
        val rLon = roundCoord(lon)
        if (!rLat.isFinite() || !rLon.isFinite()) return false
        val ageMs = nowMs - cached.fetchedAtMs
        if (ageMs < 0L || ageMs >= CACHE_TTL_MS) return false
        return abs(cached.roundedLat - rLat) < 0.005 && abs(cached.roundedLon - rLon) < 0.005
    }

    fun classifyHazard(wmoCode: Int, usAqi: Int?): HazardAlert = when {
        wmoCode in setOf(95, 96, 99) -> HazardAlert.THUNDERSTORM
        wmoCode in setOf(65, 67, 82) -> HazardAlert.HEAVY_RAIN
        wmoCode in setOf(45, 48) -> HazardAlert.FOG
        usAqi != null && usAqi >= 151 -> HazardAlert.POOR_AQI
        else -> HazardAlert.NONE
    }

    fun describeWmoCode(code: Int): String = when (code) {
        0 -> "CLEAR"
        1, 2 -> "PARTLY CLOUDY"
        3 -> "OVERCAST"
        45, 48 -> "FOG"
        51, 53, 55, 56, 57 -> "DRIZZLE"
        61, 63, 66, 80, 81 -> "RAIN"
        65, 67, 82 -> "HEAVY RAIN"
        71, 73, 75, 77, 85, 86 -> "SNOW"
        95, 96, 99 -> "THUNDERSTORM"
        else -> "UNKNOWN"
    }

    fun buildForecastUrl(roundedLat: Double, roundedLon: Double): String =
        String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=auto",
            roundedLat,
            roundedLon
        )

    fun buildAirQualityUrl(roundedLat: Double, roundedLon: Double): String =
        String.format(
            Locale.US,
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.2f&longitude=%.2f&current=us_aqi",
            roundedLat,
            roundedLon
        )

    fun parseCombined(
        forecastJson: String,
        airQualityJson: String?,
        roundedLat: Double,
        roundedLon: Double,
        fetchedAtMs: Long
    ): WeatherSnapshot? {
        return try {
            val root = JSONObject(forecastJson)
            val current = root.optJSONObject("current") ?: return null
            if (!current.has("temperature_2m") || !current.has("weather_code")) return null

            val temp = current.getDouble("temperature_2m")
            if (!temp.isFinite()) return null
            val code = current.getInt("weather_code")
            val wind = current.optDouble("wind_speed_10m", 0.0).let { if (it.isFinite()) it else 0.0 }
            val humidity = if (current.has("relative_humidity_2m") && !current.isNull("relative_humidity_2m")) {
                current.optInt("relative_humidity_2m")
            } else {
                null
            }

            val usAqi = parseAirQualityJson(airQualityJson)
            WeatherSnapshot(
                temperatureC = temp,
                weatherCode = code,
                conditionLabel = describeWmoCode(code),
                windKmh = wind,
                humidityPct = humidity,
                usAqi = usAqi,
                hazard = classifyHazard(code, usAqi),
                roundedLat = roundedLat,
                roundedLon = roundedLon,
                fetchedAtMs = fetchedAtMs
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseAirQualityJson(json: String?): Int? {
        if (json.isNullOrBlank()) return null
        return try {
            val root = JSONObject(json)
            val current = root.optJSONObject("current") ?: return null
            if (current.has("us_aqi") && !current.isNull("us_aqi")) {
                val v = current.getInt("us_aqi")
                if (v >= 0) v else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun fetchWeather(lat: Double, lon: Double, nowMs: Long = System.currentTimeMillis()): WeatherSnapshot? {
        val rLat = roundCoord(lat)
        val rLon = roundCoord(lon)
        if (!rLat.isFinite() || !rLon.isFinite()) return null

        val forecastBody = httpGet(buildForecastUrl(rLat, rLon)) ?: return null
        val aqiBody = httpGet(buildAirQualityUrl(rLat, rLon))
        return parseCombined(forecastBody, aqiBody, rLat, rLon, nowMs)
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
