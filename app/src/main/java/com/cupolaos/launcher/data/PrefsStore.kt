package com.cupolaos.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.cupolaos.launcher.BuildConfig
import com.cupolaos.launcher.theme.ThemeMode
import java.util.Locale

enum class CarBodyStyle(val label: String) {
    HATCH_3D("COMPACT HATCH"),
    SEDAN_3D("SEDAN"),
    SUV_3D("SUV / CROSSOVER"),
    TRUCK_3D("PICKUP TRUCK"),
    EON_MAGNA("EON MAGNA+")
}

data class GeoPin(val lat: Double, val lon: Double)

class PrefsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("cupola_prefs", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = try {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.NIGHT.name) ?: ThemeMode.NIGHT.name)
        } catch (_: Exception) {
            ThemeMode.NIGHT
        }
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var autoSolarEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SOLAR, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SOLAR, value).apply()

    var autoClockSwapEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CLOCK_SWAP, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CLOCK_SWAP, value).apply()

    var overspeedLimitKmh: Int
        get() = prefs.getInt(KEY_OVERSPEED_LIMIT, 100)
        set(value) = prefs.edit().putInt(KEY_OVERSPEED_LIMIT, value.coerceIn(0, 250)).apply()

    var overspeedChimeEnabled: Boolean
        get() = prefs.getBoolean(KEY_OVERSPEED_CHIME, true)
        set(value) = prefs.edit().putBoolean(KEY_OVERSPEED_CHIME, value).apply()

    var sdvcEnabled: Boolean
        get() = prefs.getBoolean(KEY_SDVC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SDVC_ENABLED, value).apply()

    var sdvcBand1Kmh: Int
        get() = prefs.getInt(KEY_SDVC_BAND1, 60)
        set(value) = prefs.edit().putInt(KEY_SDVC_BAND1, value.coerceIn(30, 140)).apply()

    var sdvcBand2Kmh: Int
        get() = prefs.getInt(KEY_SDVC_BAND2, 90)
        set(value) = prefs.edit().putInt(KEY_SDVC_BAND2, value.coerceIn(50, 180)).apply()

    var unitSystem: UnitSystem
        get() {
            val saved = prefs.getString(KEY_UNIT_SYSTEM, null)
            if (saved != null) {
                return try {
                    UnitSystem.valueOf(saved)
                } catch (_: Exception) {
                    UnitSystem.METRIC
                }
            }
            return if (BuildConfig.IS_PUBLIC_EDITION) {
                UnitFormatter.defaultUnitSystemForLocale(Locale.getDefault().country)
            } else {
                UnitSystem.METRIC
            }
        }
        set(value) = prefs.edit().putString(KEY_UNIT_SYSTEM, value.name).apply()

    var carBodyStyle: CarBodyStyle
        get() {
            val defaultName = BuildConfig.DEFAULT_CAR_STYLE
            val raw = prefs.getString(KEY_CAR_STYLE, defaultName) ?: defaultName
            return when (raw) {
                "HATCHBACK" -> CarBodyStyle.HATCH_3D
                "SEDAN" -> CarBodyStyle.SEDAN_3D
                "SUV" -> CarBodyStyle.SUV_3D
                else -> try {
                    CarBodyStyle.valueOf(raw)
                } catch (_: Exception) {
                    CarBodyStyle.HATCH_3D
                }
            }
        }
        set(value) = prefs.edit().putString(KEY_CAR_STYLE, value.name).apply()

    var customVehicleName: String
        get() = prefs.getString(KEY_CUSTOM_VEHICLE_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_VEHICLE_NAME, value.trim().take(24)).apply()

    var carColorHex: Int
        get() = prefs.getInt(KEY_CAR_COLOR, BuildConfig.DEFAULT_CAR_COLOR)
        set(value) = prefs.edit().putInt(KEY_CAR_COLOR, value).apply()

    var carPhotoPath: String?
        get() = prefs.getString(KEY_CAR_PHOTO, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_CAR_PHOTO, value).apply()

    var tankCapacityLiters: Double
        get() = java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_TANK_LITERS, java.lang.Double.doubleToRawLongBits(BuildConfig.DEFAULT_TANK_LITERS))
        )
        set(value) = prefs.edit().putLong(KEY_TANK_LITERS, java.lang.Double.doubleToRawLongBits(value.coerceIn(5.0, 200.0))).apply()

    var currencyPrefix: String
        get() {
            val saved = prefs.getString(KEY_CURRENCY, null)
            if (!saved.isNullOrBlank()) return saved
            return if (BuildConfig.IS_PUBLIC_EDITION) {
                UnitFormatter.defaultCurrencyForLocale(Locale.getDefault().country)
            } else {
                "Rs"
            }
        }
        set(value) = prefs.edit().putString(KEY_CURRENCY, value.take(4)).apply()

    var gpsDistanceSinceLastFillKm: Double
        get() = java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_GPS_DIST_SINCE_FILL, java.lang.Double.doubleToRawLongBits(0.0))
        )
        set(value) = prefs.edit().putLong(KEY_GPS_DIST_SINCE_FILL, java.lang.Double.doubleToRawLongBits(value.coerceAtLeast(0.0))).apply()

    var defaultMapsPackage: String?
        get() = prefs.getString(KEY_MAPS_PKG, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_MAPS_PKG, value).apply()

    var bootChimeEnabled: Boolean
        get() = prefs.getBoolean(KEY_BOOT_CHIME, false)
        set(value) = prefs.edit().putBoolean(KEY_BOOT_CHIME, value).apply()

    var tripServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_TRIP_SERVICE, false)
        set(value) = prefs.edit().putBoolean(KEY_TRIP_SERVICE, value).apply()

    var obdEnabled: Boolean
        get() = prefs.getBoolean(KEY_OBD_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_OBD_ENABLED, value).apply()

    var obdDeviceMac: String?
        get() = prefs.getString(KEY_OBD_MAC, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_OBD_MAC, value).apply()

    var projectionAutoLaunchEnabled: Boolean
        get() = prefs.getBoolean(KEY_PROJ_AUTO, false)
        set(value) = prefs.edit().putBoolean(KEY_PROJ_AUTO, value).apply()

    var projectionPackage: String?
        get() = prefs.getString(KEY_PROJ_PKG, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_PROJ_PKG, value).apply()

    var projectionPhoneMac: String?
        get() = prefs.getString(KEY_PROJ_PHONE_MAC, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_PROJ_PHONE_MAC, value).apply()

    var lastLat: Double?
        get() = if (prefs.contains(KEY_LAST_LAT)) java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LAT, 0L)) else null
        set(value) {
            if (value == null) prefs.edit().remove(KEY_LAST_LAT).apply()
            else prefs.edit().putLong(KEY_LAST_LAT, java.lang.Double.doubleToRawLongBits(value)).apply()
        }

    var lastLon: Double?
        get() = if (prefs.contains(KEY_LAST_LON)) java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LON, 0L)) else null
        set(value) {
            if (value == null) prefs.edit().remove(KEY_LAST_LON).apply()
            else prefs.edit().putLong(KEY_LAST_LON, java.lang.Double.doubleToRawLongBits(value)).apply()
        }

    fun getDockSlotPackage(index: Int): String? =
        prefs.getString("dock_slot_$index", null)?.takeIf { it.isNotBlank() }

    fun setDockSlotPackage(index: Int, packageName: String?) {
        prefs.edit().putString("dock_slot_$index", packageName).apply()
    }

    fun getHomePin(): GeoPin? = readPin(KEY_HOME_LAT, KEY_HOME_LON)
    fun setHomePin(pin: GeoPin?) = writePin(KEY_HOME_LAT, KEY_HOME_LON, pin)

    fun getWorkPin(): GeoPin? = readPin(KEY_WORK_LAT, KEY_WORK_LON)
    fun setWorkPin(pin: GeoPin?) = writePin(KEY_WORK_LAT, KEY_WORK_LON, pin)

    fun getParkedPin(): GeoPin? = readPin(KEY_PARKED_LAT, KEY_PARKED_LON)
    fun getParkedTimestampMs(): Long = prefs.getLong(KEY_PARKED_TS, 0L)
    fun setParkedPin(pin: GeoPin?, timestampMs: Long) {
        writePin(KEY_PARKED_LAT, KEY_PARKED_LON, pin)
        prefs.edit().putLong(KEY_PARKED_TS, timestampMs).apply()
    }

    private fun readPin(latKey: String, lonKey: String): GeoPin? {
        if (!prefs.contains(latKey) || !prefs.contains(lonKey)) return null
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong(latKey, 0L))
        val lon = java.lang.Double.longBitsToDouble(prefs.getLong(lonKey, 0L))
        return if (lat.isFinite() && lon.isFinite()) GeoPin(lat, lon) else null
    }

    private fun writePin(latKey: String, lonKey: String, pin: GeoPin?) {
        val e = prefs.edit()
        if (pin == null) {
            e.remove(latKey).remove(lonKey)
        } else {
            e.putLong(latKey, java.lang.Double.doubleToRawLongBits(pin.lat))
            e.putLong(lonKey, java.lang.Double.doubleToRawLongBits(pin.lon))
        }
        e.apply()
    }

    companion object {
        private const val KEY_THEME = "theme_mode"
        private const val KEY_AUTO_SOLAR = "auto_solar"
        private const val KEY_AUTO_CLOCK_SWAP = "auto_clock_swap"
        private const val KEY_OVERSPEED_LIMIT = "overspeed_limit"
        private const val KEY_OVERSPEED_CHIME = "overspeed_chime"
        private const val KEY_SDVC_ENABLED = "sdvc_enabled"
        private const val KEY_SDVC_BAND1 = "sdvc_band1"
        private const val KEY_SDVC_BAND2 = "sdvc_band2"
        private const val KEY_UNIT_SYSTEM = "unit_system"
        private const val KEY_CUSTOM_VEHICLE_NAME = "custom_vehicle_name"
        private const val KEY_CAR_STYLE = "car_style"
        private const val KEY_CAR_COLOR = "car_color"
        private const val KEY_CAR_PHOTO = "car_photo"
        private const val KEY_TANK_LITERS = "tank_liters"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_GPS_DIST_SINCE_FILL = "gps_dist_since_fill"
        private const val KEY_MAPS_PKG = "maps_pkg"
        private const val KEY_BOOT_CHIME = "boot_chime"
        private const val KEY_TRIP_SERVICE = "trip_service"
        private const val KEY_OBD_ENABLED = "obd_enabled"
        private const val KEY_OBD_MAC = "obd_mac"
        private const val KEY_PROJ_AUTO = "proj_auto"
        private const val KEY_PROJ_PKG = "proj_pkg"
        private const val KEY_PROJ_PHONE_MAC = "proj_phone_mac"
        private const val KEY_LAST_LAT = "last_lat"
        private const val KEY_LAST_LON = "last_lon"
        private const val KEY_HOME_LAT = "home_lat"
        private const val KEY_HOME_LON = "home_lon"
        private const val KEY_WORK_LAT = "work_lat"
        private const val KEY_WORK_LON = "work_lon"
        private const val KEY_PARKED_LAT = "parked_lat"
        private const val KEY_PARKED_LON = "parked_lon"
        private const val KEY_PARKED_TS = "parked_ts"
    }
}
