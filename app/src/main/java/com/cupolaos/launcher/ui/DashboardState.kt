package com.cupolaos.launcher.ui

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.data.FuelAlertLevel
import com.cupolaos.launcher.data.UnitSystem
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.weather.WeatherSnapshot

data class DockSlotUi(
    val index: Int,
    val packageName: String? = null,
    val label: String = "+",
    val icon: Drawable? = null
)

/**
 * Immutable complete UI state rendered by [com.cupolaos.launcher.ui.views.DashboardView].
 * Defaults represent 100% honest empty/offline runtime state (zero mock data).
 */
data class DashboardState(
    val themeMode: ThemeMode = ThemeMode.NIGHT,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val hasGpsFix: Boolean = false,
    val speedKmh: Float? = null,
    val isBraking: Boolean = false,
    val brakingIntensity: Float = 0f,
    val overspeedLimitKmh: Int = 100,
    val isOverspeed: Boolean = false,
    val stationarySeconds: Long = 0L,
    val autoClockSwapEnabled: Boolean = true,
    val clockText: String = "--:--",
    val dateText: String = "---",
    val tripDistanceKm: Double = 0.0,
    val tripDurationSec: Long = 0L,
    val headingDeg: Float? = null,
    val altitudeM: Float? = null,
    val inclinePct: Float? = null,
    val sprintOverlayVisible: Boolean = false,
    val sprintArmed: Boolean = false,
    val sprint0to60Sec: Float? = null,
    val sprint0to100Sec: Float? = null,
    val btConnected: Boolean = false,
    val networkOnline: Boolean = false,
    val isMuted: Boolean = false,
    val dockSlots: List<DockSlotUi> = List(4) { DockSlotUi(it) },
    val carStyle: CarBodyStyle = CarBodyStyle.HATCH_3D,
    val customVehicleName: String = "",
    val carColorHex: Int = 0xFF94A3B8.toInt(),
    val carPhotoBitmap: Bitmap? = null,
    val fuelDteKm: Double? = null,
    val fuelRollingKmPerL: Double? = null,
    val fuelMonthlySpend: Double? = null,
    val fuelCurrency: String = "Rs",
    val fuelTankCapacityLiters: Double = 45.0,
    val fuelAlertLevel: FuelAlertLevel = FuelAlertLevel.NONE,
    val hasHomePin: Boolean = false,
    val hasWorkPin: Boolean = false,
    val mediaTitle: String? = null,
    val mediaArtist: String? = null,
    val mediaSource: String? = null,
    val mediaIsPlaying: Boolean = false,
    val mediaAlbumArt: Bitmap? = null,
    val weather: WeatherSnapshot? = null,
    val obdEnabled: Boolean = false,
    val obdConnected: Boolean = false,
    val obdVoltageV: Float? = null,
    val obdCoolantTempC: Int? = null,
    val obdRpm: Int? = null,
    val obdDtcCount: Int = 0,
    val bootBannerVisible: Boolean = false
)
