package com.cupolaos.launcher.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class CupolaDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE fuel_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                odometer_km REAL,
                trip_delta_km REAL,
                amount_paid REAL NOT NULL,
                price_per_liter REAL,
                liters REAL,
                is_full_tank INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE trips (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                start_time_ms INTEGER NOT NULL,
                end_time_ms INTEGER NOT NULL,
                distance_km REAL NOT NULL,
                duration_sec INTEGER NOT NULL,
                avg_speed_kmh REAL NOT NULL,
                max_speed_kmh REAL NOT NULL,
                end_lat REAL,
                end_lon REAL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE weather_cache (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                temp_c REAL NOT NULL,
                weather_code INTEGER NOT NULL,
                wind_kmh REAL NOT NULL,
                humidity_pct INTEGER,
                us_aqi INTEGER,
                rounded_lat REAL NOT NULL,
                rounded_lon REAL NOT NULL,
                fetched_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 initial schema
    }

    companion object {
        private const val DB_NAME = "cupola_os.db"
        private const val DB_VERSION = 1
    }
}
