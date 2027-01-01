package com.cupolaos.launcher.preview

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.DisplayMetrics
import android.view.View
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.data.FuelAlertLevel
import com.cupolaos.launcher.data.UnitSystem
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.ui.DashboardState
import com.cupolaos.launcher.ui.DockSlotUi
import com.cupolaos.launcher.ui.views.DashboardActions
import com.cupolaos.launcher.ui.views.DashboardView
import com.cupolaos.launcher.weather.HazardAlert
import com.cupolaos.launcher.weather.WeatherSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Headless Robolectric Native Graphics renderer for visual QA of Cupola OS.
 * Synthetic fixtures live strictly inside this test — never in runtime code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardPreviewRendererTest {

    private val noOpActions = object : DashboardActions {
        override fun onDockClick(slotIndex: Int) {}
        override fun onDockLongClick(slotIndex: Int) {}
        override fun onAllAppsClick() {}
        override fun onMuteClick() {}
        override fun onEclipseToggle() {}
        override fun onSettingsClick() {}
        override fun onSpeedometerClick() {}
        override fun onSpeedometerLongClick() {}
        override fun onCarClick() {}
        override fun onFuelBarClick() {}
        override fun onMapsClick() {}
        override fun onHomePinClick() {}
        override fun onHomePinLongClick() {}
        override fun onWorkPinClick() {}
        override fun onWorkPinLongClick() {}
        override fun onMediaPrev() {}
        override fun onMediaPlayPause() {}
        override fun onMediaNext() {}
        override fun onWeatherClick() {}
    }

    private fun sampleDock(): List<DockSlotUi> = listOf(
        DockSlotUi(0, "com.zlink.carplay", "ZLINK"),
        DockSlotUi(1, "com.spotify.music", "SPOTIFY"),
        DockSlotUi(2, "com.oem.fmradio", "RADIO"),
        DockSlotUi(3, "com.oem.dspeq", "DSP EQ")
    )

    private fun sampleAlbumArt(): Bitmap {
        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF1F2937.toInt()
        c.drawRect(0f, 0f, 128f, 128f, p)
        p.color = 0xFFF59E0B.toInt()
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        c.drawCircle(64f, 64f, 40f, p)
        p.style = Paint.Style.FILL
        c.drawCircle(64f, 64f, 10f, p)
        return bmp
    }

    private fun baseDrivingState(theme: ThemeMode = ThemeMode.NIGHT): DashboardState = DashboardState(
        themeMode = theme,
        hasGpsFix = true,
        speedKmh = 84f,
        overspeedLimitKmh = 100,
        isOverspeed = false,
        stationarySeconds = 0L,
        clockText = "14:32",
        dateText = "SUN 27 DEC",
        tripDistanceKm = 24.6,
        tripDurationSec = 1480L,
        headingDeg = 42f,
        altitudeM = 918f,
        inclinePct = 1.8f,
        btConnected = true,
        networkOnline = true,
        isMuted = false,
        dockSlots = sampleDock(),
        carStyle = CarBodyStyle.HATCH_3D,
        customVehicleName = "VW GOLF GTI",
        carColorHex = 0xFF94A3B8.toInt(),
        fuelDteKm = 412.0,
        fuelRollingKmPerL = 16.4,
        fuelMonthlySpend = 4200.0,
        fuelCurrency = "Rs",
        fuelTankCapacityLiters = 45.0,
        fuelAlertLevel = FuelAlertLevel.NORMAL,
        hasHomePin = true,
        hasWorkPin = true,
        mediaTitle = "Midnight City",
        mediaArtist = "M83",
        mediaSource = "SPOTIFY",
        mediaIsPlaying = true,
        mediaAlbumArt = sampleAlbumArt(),
        weather = WeatherSnapshot(
            temperatureC = 26.0,
            weatherCode = 1,
            conditionLabel = "PARTLY CLOUDY",
            windKmh = 12.0,
            humidityPct = 58,
            usAqi = 42,
            hazard = HazardAlert.NONE,
            roundedLat = 12.97,
            roundedLon = 77.59,
            fetchedAtMs = 1_700_000_000_000L
        )
    )

    @Test
    fun renderAllRequiredDashboardPreviews() {
        val outDir = resolvePreviewsDir()
        outDir.mkdirs()

        // 1. 1280x720 Night (primary driving)
        renderToPng(File(outDir, "1280x720_night.png"), 1280, 720, baseDrivingState(ThemeMode.NIGHT))

        // 2. 1280x720 Day (Western US Imperial mode: MPH, MI, F, MPG, $, Pickup Truck)
        renderToPng(
            File(outDir, "1280x720_day.png"),
            1280,
            720,
            baseDrivingState(ThemeMode.DAY).copy(
                unitSystem = UnitSystem.IMPERIAL,
                fuelCurrency = "$",
                fuelMonthlySpend = 165.0,
                speedKmh = 0f,
                stationarySeconds = 45L,
                carStyle = CarBodyStyle.TRUCK_3D,
                customVehicleName = "FORD F-150",
                carColorHex = 0xFF475569.toInt(),
                fuelDteKm = 48.0,
                fuelAlertLevel = FuelAlertLevel.AMBER
            )
        )

        // 3. 1280x720 Eclipse (highway night stealth #050505 + dim amber)
        renderToPng(
            File(outDir, "1280x720_eclipse.png"),
            1280,
            720,
            baseDrivingState(ThemeMode.ECLIPSE).copy(
                speedKmh = 92f,
                clockText = "23:48"
            )
        )

        // 4. 1280x720 Overspeed alert + Hard Braking flare + Muted active state + Red fuel alert + 3D Sedan
        renderToPng(
            File(outDir, "1280x720_overspeed.png"),
            1280,
            720,
            baseDrivingState(ThemeMode.NIGHT).copy(
                speedKmh = 118f,
                isBraking = true,
                brakingIntensity = 0.9f,
                overspeedLimitKmh = 100,
                isOverspeed = true,
                isMuted = true,
                carStyle = CarBodyStyle.SEDAN_3D,
                customVehicleName = "HONDA CIVIC",
                carColorHex = 0xFFC41E2A.toInt(),
                fuelDteKm = 22.0,
                fuelAlertLevel = FuelAlertLevel.RED
            )
        )

        // 5. 1280x720 Weather Hazard Alert + OBD-II Coolant Overheat Callout + 3D SUV
        renderToPng(
            File(outDir, "1280x720_weather_alert.png"),
            1280,
            720,
            baseDrivingState(ThemeMode.NIGHT).copy(
                carStyle = CarBodyStyle.SUV_3D,
                customVehicleName = "TOYOTA RAV4",
                carColorHex = 0xFFD97706.toInt(),
                obdEnabled = true,
                obdConnected = true,
                obdVoltageV = 14.1f,
                obdCoolantTempC = 106,
                obdRpm = 2450,
                obdDtcCount = 0,
                weather = WeatherSnapshot(
                    temperatureC = 21.0,
                    weatherCode = 95,
                    conditionLabel = "THUNDERSTORM",
                    windKmh = 38.0,
                    humidityPct = 92,
                    usAqi = 178,
                    hazard = HazardAlert.THUNDERSTORM,
                    roundedLat = 12.97,
                    roundedLon = 77.59,
                    fetchedAtMs = 1_700_000_000_000L
                )
            )
        )

        // 6. 1280x720 Offline / Empty (100% honest zero-mock public default)
        renderToPng(
            File(outDir, "1280x720_offline_empty.png"),
            1280,
            720,
            DashboardState(
                themeMode = ThemeMode.NIGHT,
                clockText = "08:15",
                dateText = "SUN 27 DEC"
            )
        )

        // 7. 1024x600 Night (Personal flavor showcase: Hyundai Eon Magna+ Red Passion)
        renderToPng(
            File(outDir, "1024x600_night.png"),
            1024,
            600,
            baseDrivingState(ThemeMode.NIGHT).copy(
                carStyle = CarBodyStyle.EON_MAGNA,
                customVehicleName = "",
                carColorHex = 0xFFC41E2A.toInt()
            )
        )

        // 8. 1920x720 Night (ultra-wide panoramic head unit)
        renderToPng(File(outDir, "1920x720_night.png"), 1920, 720, baseDrivingState(ThemeMode.NIGHT))

        // 9. 720x1280 Portrait
        renderToPng(File(outDir, "720x1280_portrait.png"), 720, 1280, baseDrivingState(ThemeMode.NIGHT))
    }

    private fun renderToPng(outputFile: File, widthPx: Int, heightPx: Int, state: DashboardState) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()

        // Configure exact target viewport metrics (160dpi / mdpi: 1dp == 1px)
        val dm = activity.resources.displayMetrics
        dm.density = 1.0f
        dm.scaledDensity = 1.0f
        dm.densityDpi = DisplayMetrics.DENSITY_MEDIUM
        dm.widthPixels = widthPx
        dm.heightPixels = heightPx

        val cfg = Configuration(activity.resources.configuration).apply {
            orientation = if (widthPx >= heightPx) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            screenWidthDp = widthPx
            screenHeightDp = heightPx
        }
        @Suppress("DEPRECATION")
        activity.resources.updateConfiguration(cfg, dm)
        // Re-assert exact display metrics after updateConfiguration
        activity.resources.displayMetrics.density = 1.0f
        activity.resources.displayMetrics.densityDpi = DisplayMetrics.DENSITY_MEDIUM
        activity.resources.displayMetrics.widthPixels = widthPx
        activity.resources.displayMetrics.heightPixels = heightPx

        val view = DashboardView(activity, noOpActions)
        view.render(state)

        val wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, widthPx, heightPx)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)

        FileOutputStream(outputFile).use { fos ->
            assertTrue("PNG compress failed for ${outputFile.name}", bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos))
        }
        bitmap.recycle()
        assertTrue("Output file missing: ${outputFile.absolutePath}", outputFile.exists() && outputFile.length() > 1000L)
    }

    private fun resolvePreviewsDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val root = if (cwd.name == "app") cwd.parentFile else cwd
        return File(root, "previews")
    }
}
