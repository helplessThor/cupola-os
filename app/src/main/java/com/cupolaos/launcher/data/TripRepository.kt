package com.cupolaos.launcher.data

import android.content.ContentValues
import android.content.Context
import com.cupolaos.launcher.telemetry.CompletedTrip
import com.cupolaos.launcher.telemetry.ParkedPin

data class SavedTrip(
    val id: Long,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val distanceKm: Double,
    val durationSec: Long,
    val avgSpeedKmh: Float,
    val maxSpeedKmh: Float,
    val endLat: Double?,
    val endLon: Double?
)

class TripRepository(context: Context, private val prefs: PrefsStore) {
    private val dbHelper = CupolaDbHelper(context.applicationContext)

    fun saveTrip(trip: CompletedTrip): Long {
        val cv = ContentValues().apply {
            put("start_time_ms", trip.startTimeMs)
            put("end_time_ms", trip.endTimeMs)
            put("distance_km", trip.distanceKm)
            put("duration_sec", trip.durationSec)
            put("avg_speed_kmh", trip.avgSpeedKmh)
            put("max_speed_kmh", trip.maxSpeedKmh)
            if (trip.endLat != null) put("end_lat", trip.endLat) else putNull("end_lat")
            if (trip.endLon != null) put("end_lon", trip.endLon) else putNull("end_lon")
        }
        return dbHelper.writableDatabase.insert("trips", null, cv)
    }

    fun saveParkedPin(pin: ParkedPin) {
        prefs.setParkedPin(GeoPin(pin.lat, pin.lon), pin.timestampMs)
    }

    fun getRecentTrips(limit: Int = 30): List<SavedTrip> {
        val out = mutableListOf<SavedTrip>()
        dbHelper.readableDatabase.query(
            "trips",
            null,
            null,
            null,
            null,
            null,
            "end_time_ms DESC",
            limit.toString()
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    SavedTrip(
                        id = c.getLong(0),
                        startTimeMs = c.getLong(1),
                        endTimeMs = c.getLong(2),
                        distanceKm = c.getDouble(3),
                        durationSec = c.getLong(4),
                        avgSpeedKmh = c.getFloat(5),
                        maxSpeedKmh = c.getFloat(6),
                        endLat = if (c.isNull(7)) null else c.getDouble(7),
                        endLon = if (c.isNull(8)) null else c.getDouble(8)
                    )
                )
            }
        }
        return out
    }

    fun clearTrips() {
        dbHelper.writableDatabase.delete("trips", null, null)
    }
}
