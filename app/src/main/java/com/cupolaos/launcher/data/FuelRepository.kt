package com.cupolaos.launcher.data

import android.content.ContentValues
import android.content.Context
import com.cupolaos.launcher.weather.OpenMeteoClient
import com.cupolaos.launcher.weather.WeatherSnapshot

class FuelRepository(context: Context, private val prefs: PrefsStore) {
    private val dbHelper = CupolaDbHelper(context.applicationContext)

    fun addEntry(entry: FuelEntry): Long {
        val cv = ContentValues().apply {
            put("timestamp_ms", entry.timestampMs)
            if (entry.odometerKm != null) put("odometer_km", entry.odometerKm) else putNull("odometer_km")
            if (entry.tripDeltaKm != null) put("trip_delta_km", entry.tripDeltaKm) else putNull("trip_delta_km")
            put("amount_paid", entry.amountPaid)
            if (entry.pricePerLiter != null) put("price_per_liter", entry.pricePerLiter) else putNull("price_per_liter")
            if (entry.liters != null) put("liters", entry.liters) else putNull("liters")
            put("is_full_tank", if (entry.isFullTank) 1 else 0)
        }
        val id = dbHelper.writableDatabase.insert("fuel_logs", null, cv)
        // Reset GPS distance counter since this fill-up
        prefs.gpsDistanceSinceLastFillKm = 0.0
        return id
    }

    fun deleteEntry(id: Long) {
        dbHelper.writableDatabase.delete("fuel_logs", "id = ?", arrayOf(id.toString()))
    }

    fun getAllEntries(): List<FuelEntry> {
        val out = mutableListOf<FuelEntry>()
        dbHelper.readableDatabase.query(
            "fuel_logs",
            null,
            null,
            null,
            null,
            null,
            "timestamp_ms DESC"
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    FuelEntry(
                        id = c.getLong(0),
                        timestampMs = c.getLong(1),
                        odometerKm = if (c.isNull(2)) null else c.getDouble(2),
                        tripDeltaKm = if (c.isNull(3)) null else c.getDouble(3),
                        amountPaid = c.getDouble(4),
                        pricePerLiter = if (c.isNull(5)) null else c.getDouble(5),
                        liters = if (c.isNull(6)) null else c.getDouble(6),
                        isFullTank = c.getInt(7) != 0
                    )
                )
            }
        }
        return out
    }

    fun getSummary(nowMs: Long = System.currentTimeMillis()): FuelSummary {
        return FuelCalculator.computeSummary(
            entries = getAllEntries(),
            tankCapacityLiters = prefs.tankCapacityLiters,
            gpsDistanceSinceLastFillKm = prefs.gpsDistanceSinceLastFillKm,
            nowEpochMillis = nowMs
        )
    }

    fun addDrivenDistanceKm(deltaKm: Double) {
        if (deltaKm.isFinite() && deltaKm > 0.0) {
            prefs.gpsDistanceSinceLastFillKm += deltaKm
        }
    }

    fun saveWeatherCache(snapshot: WeatherSnapshot) {
        val cv = ContentValues().apply {
            put("id", 1)
            put("temp_c", snapshot.temperatureC)
            put("weather_code", snapshot.weatherCode)
            put("wind_kmh", snapshot.windKmh)
            if (snapshot.humidityPct != null) put("humidity_pct", snapshot.humidityPct) else putNull("humidity_pct")
            if (snapshot.usAqi != null) put("us_aqi", snapshot.usAqi) else putNull("us_aqi")
            put("rounded_lat", snapshot.roundedLat)
            put("rounded_lon", snapshot.roundedLon)
            put("fetched_at_ms", snapshot.fetchedAtMs)
        }
        dbHelper.writableDatabase.replace("weather_cache", null, cv)
    }

    fun loadWeatherCache(): WeatherSnapshot? {
        return try {
            dbHelper.readableDatabase.query("weather_cache", null, "id = 1", null, null, null, null).use { c ->
                if (!c.moveToFirst()) return null
                val temp = c.getDouble(1)
                val code = c.getInt(2)
                val wind = c.getDouble(3)
                val humidity = if (c.isNull(4)) null else c.getInt(4)
                val aqi = if (c.isNull(5)) null else c.getInt(5)
                val lat = c.getDouble(6)
                val lon = c.getDouble(7)
                val ts = c.getLong(8)
                WeatherSnapshot(
                    temperatureC = temp,
                    weatherCode = code,
                    conditionLabel = OpenMeteoClient.describeWmoCode(code),
                    windKmh = wind,
                    humidityPct = humidity,
                    usAqi = aqi,
                    hazard = OpenMeteoClient.classifyHazard(code, aqi),
                    roundedLat = lat,
                    roundedLon = lon,
                    fetchedAtMs = ts
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
