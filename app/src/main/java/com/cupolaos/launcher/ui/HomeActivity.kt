package com.cupolaos.launcher.ui

import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.cupolaos.launcher.data.FuelRepository
import com.cupolaos.launcher.data.GeoPin
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.data.TripRepository
import com.cupolaos.launcher.media.MediaControllerBridge
import com.cupolaos.launcher.obd.Obd2Client
import com.cupolaos.launcher.system.AppScanner
import com.cupolaos.launcher.system.AudioChime
import com.cupolaos.launcher.telemetry.TelemetryEngine
import com.cupolaos.launcher.telemetry.TripTrackingService
import com.cupolaos.launcher.theme.SolarCalc
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.dialogs.AllAppsDialog
import com.cupolaos.launcher.ui.dialogs.AppPickerDialog
import com.cupolaos.launcher.ui.dialogs.FuelLogDialog
import com.cupolaos.launcher.ui.dialogs.PinEditorDialog
import com.cupolaos.launcher.ui.dialogs.TripHistoryDialog
import com.cupolaos.launcher.ui.dialogs.VehicleGarageDialog
import com.cupolaos.launcher.ui.views.DashboardActions
import com.cupolaos.launcher.ui.views.DashboardView
import com.cupolaos.launcher.weather.OpenMeteoClient
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Primary Car Home Launcher Activity (CATEGORY_HOME, CATEGORY_DEFAULT, singleTask).
 * Pure android.app.Activity — zero AppCompat/Compose/Material overhead.
 */
class HomeActivity : Activity(), DashboardActions {

    private lateinit var prefs: PrefsStore
    private lateinit var fuelRepo: FuelRepository
    private lateinit var tripRepo: TripRepository
    private lateinit var dashboardView: DashboardView
    private lateinit var telemetryEngine: TelemetryEngine
    private lateinit var mediaBridge: MediaControllerBridge
    private var obdClient: Obd2Client? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val clockFmt = SimpleDateFormat("HH:mm", Locale.US)
    private val dateFmt = SimpleDateFormat("EEE dd MMM", Locale.US)

    private var state = DashboardState()
    private var preEclipseTheme = ThemeMode.NIGHT
    private var carPhotoBitmap: Bitmap? = null
    private var weatherInFlight = false
    private var systemReceiverRegistered = false

    private val clockTickRunnable = object : Runnable {
        override fun run() {
            updateClockAndStatus()
            mainHandler.postDelayed(this, 5_000L)
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_SHUTDOWN -> {
                    telemetryEngine.forceCloseTrip()
                    obdClient?.stop()
                }
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    updateMuteState()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsStore(this)
        fuelRepo = FuelRepository(this, prefs)
        tripRepo = TripRepository(this, prefs)

        dashboardView = DashboardView(this, this)
        setContentView(dashboardView)

        telemetryEngine = TelemetryEngine(
            context = this,
            prefs = prefs,
            onTelemetry = { update ->
                if (update.deltaDistanceKm > 0.0) {
                    fuelRepo.addDrivenDistanceKm(update.deltaDistanceKm)
                }
                val fuelSummary = fuelRepo.getSummary()
                val nextTheme = resolveSolarTheme(update.lat, update.lon)
                state = state.copy(
                    themeMode = nextTheme,
                    hasGpsFix = update.hasGpsFix,
                    speedKmh = update.speedKmh,
                    isBraking = update.isBraking,
                    brakingIntensity = update.brakingIntensity,
                    isOverspeed = update.isOverspeed,
                    overspeedLimitKmh = prefs.overspeedLimitKmh,
                    stationarySeconds = update.tripStep.stationarySec,
                    tripDistanceKm = update.tripStep.distanceKm,
                    tripDurationSec = update.tripStep.durationSec,
                    headingDeg = update.headingDeg,
                    altitudeM = update.altitudeM,
                    inclinePct = update.inclinePct,
                    sprintArmed = update.tripStep.sprintState.armed,
                    sprint0to60Sec = update.tripStep.sprintState.last0to60Sec ?: update.tripStep.sprintState.best0to60Sec,
                    sprint0to100Sec = update.tripStep.sprintState.last0to100Sec ?: update.tripStep.sprintState.best0to100Sec,
                    fuelDteKm = fuelSummary.dteKm,
                    fuelRollingKmPerL = fuelSummary.rollingKmPerL,
                    fuelMonthlySpend = fuelSummary.monthlySpend,
                    fuelAlertLevel = fuelSummary.alertLevel
                )
                renderState()
                maybeRefreshWeather(update.lat, update.lon)
            },
            onTripCompleted = { trip, pin ->
                if (trip != null || pin != null) {
                    ioExecutor.execute {
                        if (trip != null) tripRepo.saveTrip(trip)
                        if (pin != null) tripRepo.saveParkedPin(pin)
                    }
                }
            },
            onHeadingChanged = { deg ->
                state = state.copy(headingDeg = deg)
                renderState()
            }
        )

        mediaBridge = MediaControllerBridge(this) { snap ->
            mainHandler.post {
                state = state.copy(
                    mediaTitle = snap.title,
                    mediaArtist = snap.artist,
                    mediaSource = snap.sourceLabel,
                    mediaIsPlaying = snap.isPlaying,
                    mediaAlbumArt = snap.albumArt
                )
                renderState()
            }
        }

        registerSystemReceiver()
        loadInitialState()

        if (prefs.bootChimeEnabled) {
            AudioChime.playBootChime(this)
        }
        state = state.copy(bootBannerVisible = true)
        renderState()
        mainHandler.postDelayed({
            state = state.copy(bootBannerVisible = false)
            renderState()
        }, 1_600L)
    }

    override fun onResume() {
        super.onResume()
        reloadPrefsAndData()
        dashboardView.setAnimationsActive(true)
        telemetryEngine.start()
        mediaBridge.start()
        startObdIfEnabled()
        mainHandler.removeCallbacks(clockTickRunnable)
        mainHandler.post(clockTickRunnable)
        maybeRefreshWeather(prefs.lastLat, prefs.lastLon)
        syncTripService()
    }

    override fun onPause() {
        super.onPause()
        dashboardView.setAnimationsActive(false)
        mainHandler.removeCallbacks(clockTickRunnable)
        telemetryEngine.stop()
        mediaBridge.stop()
        obdClient?.stop()
    }

    override fun onDestroy() {
        unregisterSystemReceiver()
        obdClient?.stop()
        mediaBridge.releaseBitmaps()
        carPhotoBitmap?.let { if (!it.isRecycled) it.recycle() }
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Home launcher absorbs Back press so user never exits to a blank desktop.
        if (state.sprintOverlayVisible) {
            state = state.copy(sprintOverlayVisible = false)
            renderState()
        }
    }

    private fun loadInitialState() {
        val cachedWeather = fuelRepo.loadWeatherCache()
        state = state.copy(weather = cachedWeather)
        reloadPrefsAndData()
    }

    private fun reloadPrefsAndData() {
        val fuelSummary = fuelRepo.getSummary()
        val dockSlots = (0 until 4).map { idx ->
            val pkg = prefs.getDockSlotPackage(idx)
            val label = AppScanner.loadAppLabel(this, pkg) ?: "+"
            DockSlotUi(index = idx, packageName = pkg, label = label)
        }
        loadCarPhoto(prefs.carPhotoPath)
        val effectiveTheme = resolveSolarTheme(prefs.lastLat, prefs.lastLon)
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val muted = try {
            am?.isStreamMute(AudioManager.STREAM_MUSIC) == true ||
                (am?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
        } catch (_: Exception) {
            false
        }

        state = state.copy(
            themeMode = effectiveTheme,
            unitSystem = prefs.unitSystem,
            overspeedLimitKmh = prefs.overspeedLimitKmh,
            autoClockSwapEnabled = prefs.autoClockSwapEnabled,
            isMuted = muted,
            dockSlots = dockSlots,
            carStyle = prefs.carBodyStyle,
            customVehicleName = prefs.customVehicleName,
            carColorHex = prefs.carColorHex,
            carPhotoBitmap = carPhotoBitmap,
            fuelDteKm = fuelSummary.dteKm,
            fuelRollingKmPerL = fuelSummary.rollingKmPerL,
            fuelMonthlySpend = fuelSummary.monthlySpend,
            fuelCurrency = prefs.currencyPrefix,
            fuelTankCapacityLiters = prefs.tankCapacityLiters,
            fuelAlertLevel = fuelSummary.alertLevel,
            hasHomePin = prefs.getHomePin() != null,
            hasWorkPin = prefs.getWorkPin() != null,
            obdEnabled = prefs.obdEnabled
        )
        telemetryEngine.refreshSettings()
        updateClockAndStatus()
    }

    private fun resolveSolarTheme(lat: Double?, lon: Double?): ThemeMode {
        if (state.themeMode == ThemeMode.ECLIPSE || prefs.themeMode == ThemeMode.ECLIPSE) {
            return ThemeMode.ECLIPSE
        }
        if (prefs.autoSolarEnabled && lat != null && lon != null) {
            val isDay = SolarCalc.isDaytime(
                System.currentTimeMillis(),
                lat,
                lon,
                currentlyDay = state.themeMode == ThemeMode.DAY
            )
            return if (isDay) ThemeMode.DAY else ThemeMode.NIGHT
        }
        return prefs.themeMode
    }

    private fun updateClockAndStatus() {
        val now = Date()
        val netOnline = isNetworkOnline()
        val btOn = isBluetoothOn()
        state = state.copy(
            clockText = clockFmt.format(now),
            dateText = dateFmt.format(now).uppercase(Locale.US),
            networkOnline = netOnline,
            btConnected = btOn
        )
        renderState()
    }

    private fun updateMuteState() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val muted = try {
            am.isStreamMute(AudioManager.STREAM_MUSIC) || am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        } catch (_: Exception) {
            false
        }
        state = state.copy(isMuted = muted)
        renderState()
    }

    private fun renderState() {
        val palette = ThemeTokens.paletteFor(state.themeMode)
        try {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.bg
        } catch (_: Exception) {
        }
        dashboardView.render(state)
    }

    private fun maybeRefreshWeather(lat: Double?, lon: Double?, force: Boolean = false) {
        if (lat == null || lon == null || weatherInFlight) return
        if (!isNetworkOnline()) return
        val now = System.currentTimeMillis()
        if (!force && OpenMeteoClient.isCacheValid(state.weather, lat, lon, now)) return

        weatherInFlight = true
        ioExecutor.execute {
            val fresh = OpenMeteoClient.fetchWeather(lat, lon, now)
            if (fresh != null) {
                fuelRepo.saveWeatherCache(fresh)
                mainHandler.post {
                    state = state.copy(weather = fresh)
                    renderState()
                }
            }
            weatherInFlight = false
        }
    }

    private fun startObdIfEnabled() {
        if (!prefs.obdEnabled) {
            obdClient?.stop()
            obdClient = null
            return
        }
        val mac = prefs.obdDeviceMac ?: return
        val client = obdClient ?: Obd2Client(this) { snap ->
            mainHandler.post {
                state = state.copy(
                    obdConnected = snap.connected,
                    obdVoltageV = snap.voltageV,
                    obdCoolantTempC = snap.coolantTempC,
                    obdRpm = snap.rpm,
                    obdDtcCount = snap.dtcs.size
                )
                renderState()
            }
        }.also { obdClient = it }
        client.start(mac)
    }

    private fun syncTripService() {
        val intent = Intent(this, TripTrackingService::class.java)
        try {
            if (prefs.tripServiceEnabled) {
                startForegroundService(intent)
            } else {
                stopService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun loadCarPhoto(path: String?) {
        carPhotoBitmap?.let { if (!it.isRecycled) it.recycle() }
        carPhotoBitmap = null
        if (path.isNullOrBlank()) return
        val f = File(path)
        if (!f.exists()) return
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > 480 || opts.outHeight / sample > 270) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            carPhotoBitmap = BitmapFactory.decodeFile(path, decodeOpts)
        } catch (_: Exception) {
            carPhotoBitmap = null
        }
    }

    private fun isNetworkOnline(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    private fun isBluetoothOn(): Boolean {
        return try {
            val bm = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter?.isEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    private fun registerSystemReceiver() {
        if (systemReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SHUTDOWN)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(systemReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(systemReceiver, filter)
            }
            systemReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterSystemReceiver() {
        if (!systemReceiverRegistered) return
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Exception) {
        }
        systemReceiverRegistered = false
    }

    private fun launchNavigationTo(pin: GeoPin) {
        val navUri = Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f", pin.lat, pin.lon))
        val navIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            AppScanner.parseComponentKey(prefs.defaultMapsPackage)?.first?.let { setPackage(it) }
        }
        try {
            startActivity(navIntent)
            return
        } catch (_: Exception) {
        }
        val geoUri = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", pin.lat, pin.lon, pin.lat, pin.lon))
        try {
            startActivity(Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(this, "No navigation app installed", Toast.LENGTH_SHORT).show()
        }
    }

    // === DashboardActions ===

    override fun onDockClick(slotIndex: Int) {
        val pkg = prefs.getDockSlotPackage(slotIndex)
        if (pkg.isNullOrBlank()) {
            onDockLongClick(slotIndex)
        } else if (!AppScanner.launchPackage(this, pkg)) {
            Toast.makeText(this, "App unavailable — long-press to rebind", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDockLongClick(slotIndex: Int) {
        AppPickerDialog(this, state.themeMode, "BIND DOCK SLOT ${slotIndex + 1}") { app ->
            prefs.setDockSlotPackage(slotIndex, app?.componentKey)
            reloadPrefsAndData()
        }.show()
    }

    override fun onAllAppsClick() {
        AllAppsDialog(
            context = this,
            themeMode = state.themeMode,
            onLaunch = { app ->
                if (!AppScanner.launchPackage(this, app.componentKey)) {
                    Toast.makeText(this, "Unable to launch ${app.label}", Toast.LENGTH_SHORT).show()
                }
            },
            onPinToDock = { slotIndex, app ->
                prefs.setDockSlotPackage(slotIndex, app.componentKey)
                reloadPrefsAndData()
            }
        ).show()
    }

    override fun onMuteClick() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            val nextMute = !state.isMuted
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (nextMute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                0
            )
            if (!nextMute && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val safeFloor = (maxVol / 4).coerceAtLeast(1)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, safeFloor, 0)
            }
            state = state.copy(isMuted = nextMute)
            renderState()
        } catch (_: Exception) {
        }
    }

    override fun onEclipseToggle() {
        if (state.themeMode == ThemeMode.ECLIPSE) {
            prefs.themeMode = preEclipseTheme
            state = state.copy(themeMode = preEclipseTheme)
        } else {
            preEclipseTheme = state.themeMode
            prefs.themeMode = ThemeMode.ECLIPSE
            state = state.copy(themeMode = ThemeMode.ECLIPSE)
        }
        renderState()
    }

    override fun onSettingsClick() {
        try {
            startActivity(Intent(this, SettingsActivity::class.java))
        } catch (_: Exception) {
        }
    }

    override fun onSpeedometerClick() {
        if (state.themeMode == ThemeMode.ECLIPSE) return
        TripHistoryDialog(
            context = this,
            themeMode = state.themeMode,
            tripRepo = tripRepo,
            prefs = prefs,
            onNavigateToParked = { launchNavigationTo(it) },
            onToggleSprintView = {
                state = state.copy(sprintOverlayVisible = !state.sprintOverlayVisible)
                renderState()
            }
        ).show()
    }

    override fun onSpeedometerLongClick() {
        onEclipseToggle()
    }

    override fun onCarClick() {
        VehicleGarageDialog(
            context = this,
            themeMode = state.themeMode,
            prefs = prefs,
            onPickPhoto = { launchCarPhotoPicker() },
            onUpdated = { reloadPrefsAndData() }
        ).show()
    }

    private fun launchCarPhotoPicker() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(pick, REQ_PICK_CAR_PHOTO)
        } catch (_: Exception) {
            Toast.makeText(this, "No gallery picker available", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_CAR_PHOTO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                val dst = File(filesDir, "car_photo.jpg")
                contentResolver.openInputStream(uri)?.use { inp ->
                    val raw = BitmapFactory.decodeStream(inp) ?: return
                    val scale = minOf(480f / raw.width, 270f / raw.height, 1f)
                    val scaled = Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * scale).toInt().coerceAtLeast(1),
                        (raw.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                    FileOutputStream(dst).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 85, out) }
                    scaled.recycle()
                    if (raw !== scaled) raw.recycle()
                    prefs.carPhotoPath = dst.absolutePath
                    reloadPrefsAndData()
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Unable to import selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onFuelBarClick() {
        FuelLogDialog(this, state.themeMode, fuelRepo, prefs) {
            reloadPrefsAndData()
        }.show()
    }

    override fun onMapsClick() {
        val customMaps = prefs.defaultMapsPackage
        if (customMaps != null && AppScanner.launchPackage(this, customMaps)) return
        // Prefer F-Droid open-source maps or popular global/Indian nav apps automatically
        val candidates = listOf(
            "app.organicmaps",
            "net.osmand.plus",
            "net.osmand",
            "com.google.android.apps.maps",
            "com.waze",
            "com.mmi.maps"
        )
        for (pkg in candidates) {
            if (AppScanner.launchPackage(this, pkg)) return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            AppPickerDialog(this, state.themeMode, "SELECT DEFAULT MAPS APP", allowClear = false) { app ->
                prefs.defaultMapsPackage = app?.componentKey
                if (app != null) AppScanner.launchPackage(this, app.componentKey)
            }.show()
        }
    }

    override fun onHomePinClick() {
        val pin = prefs.getHomePin()
        if (pin != null) launchNavigationTo(pin) else onHomePinLongClick()
    }

    override fun onHomePinLongClick() {
        val cur = if (prefs.lastLat != null && prefs.lastLon != null) GeoPin(prefs.lastLat!!, prefs.lastLon!!) else null
        PinEditorDialog(this, state.themeMode, "HOME", prefs.getHomePin(), cur) { pin ->
            prefs.setHomePin(pin)
            reloadPrefsAndData()
        }.show()
    }

    override fun onWorkPinClick() {
        val pin = prefs.getWorkPin()
        if (pin != null) launchNavigationTo(pin) else onWorkPinLongClick()
    }

    override fun onWorkPinLongClick() {
        val cur = if (prefs.lastLat != null && prefs.lastLon != null) GeoPin(prefs.lastLat!!, prefs.lastLon!!) else null
        PinEditorDialog(this, state.themeMode, "WORK", prefs.getWorkPin(), cur) { pin ->
            prefs.setWorkPin(pin)
            reloadPrefsAndData()
        }.show()
    }

    override fun onMediaPrev() = mediaBridge.previous()
    override fun onMediaPlayPause() = mediaBridge.playPause()
    override fun onMediaNext() = mediaBridge.next()

    override fun onWeatherClick() {
        maybeRefreshWeather(prefs.lastLat, prefs.lastLon, force = true)
    }

    companion object {
        private const val REQ_PICK_CAR_PHOTO = 301
    }
}
