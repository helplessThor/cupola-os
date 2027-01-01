package com.cupolaos.launcher.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.cupolaos.launcher.BuildConfig
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.data.UnitSystem
import com.cupolaos.launcher.obd.Obd2Client
import com.cupolaos.launcher.system.AppScanner
import com.cupolaos.launcher.system.SystemDiagnostics
import com.cupolaos.launcher.system.UpdateChecker
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemePalette
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.dialogs.AppPickerDialog
import com.cupolaos.launcher.ui.dialogs.VehicleGarageDialog
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * One-screen Head-Unit Diagnostics, Permissions Checklist, ADB Xenos Commands,
 * Display/Vehicle/Telemetry/Projection/OBD-II settings, and Manual GitHub Update check.
 */
class SettingsActivity : Activity() {

    private lateinit var prefs: PrefsStore
    private lateinit var palette: ThemePalette
    private lateinit var contentCol: LinearLayout
    private val density by lazy { resources.displayMetrics.density }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsStore(this)
        rebuildUi()
    }

    override fun onResume() {
        super.onResume()
        rebuildUi()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_CAR_PHOTO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            importCarPhoto(uri)
        }
    }

    private fun rebuildUi() {
        palette = ThemeTokens.paletteFor(prefs.themeMode)
        try {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.bg
        } catch (_: Exception) {
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }

        // Top bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        val backBtn = makeBtn("BACK", palette.divider).apply {
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = "CUPOLA OS  //  SETTINGS & DIAGNOSTICS"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.08f
            setPadding(dp(16), 0, 0, 0)
        }
        topBar.addView(backBtn, LinearLayout.LayoutParams(dp(96), dp(52)))
        topBar.addView(title, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topBar)
        root.addView(hDivider())

        contentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply { addView(contentCol) }
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        populateSections()
    }

    private fun populateSections() {
        val perms = SystemDiagnostics.checkPermissions(this)
        val health = SystemDiagnostics.readDeviceHealth(this)

        // 1. Permissions Checklist
        addSectionHeader("PERMISSIONS CHECKLIST")
        addActionRow("Location (GPS Speed & Solar)", if (perms.locationGranted) "OK" else "GRANT", perms.locationGranted) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_PERM
            )
        }
        addActionRow("Notification Access (Media)", if (perms.notificationAccessGranted) "OK" else "OPEN", perms.notificationAccessGranted) {
            safeStartActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        addActionRow("Default Home Launcher", if (perms.isDefaultHome) "OK" else "SET", perms.isDefaultHome) {
            safeStartActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }
        addActionRow("Bluetooth (OBD-II & Handover)", if (perms.bluetoothGranted) "OK" else "GRANT", perms.bluetoothGranted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN), REQ_PERM)
            }
        }
        if (!BuildConfig.IS_PUBLIC_EDITION) {
            addActionRow("Install Unknown Apps (Updates)", if (perms.installUnknownAppsGranted) "OK" else "OPEN", perms.installUnknownAppsGranted) {
                safeStartActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
        }

        // 2. Head-Unit Diagnostics
        addSectionHeader("HEAD-UNIT DIAGNOSTICS")
        val tempStr = health.thermalCelsius?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--"
        addActionRow(
            "RAM: ${health.availRamMb} / ${health.totalRamMb} MB FREE   |   SOC TEMP: $tempStr",
            "TRIM RAM",
            true
        ) {
            val report = SystemDiagnostics.trimMemorySafely()
            Toast.makeText(this, "Memory trimmed — $report", Toast.LENGTH_SHORT).show()
            rebuildUi()
        }
        addActionRow(
            "Audio Routing Recovery (Unmute Media & Mode Normal)",
            "RESET AUDIO",
            true
        ) {
            resetAudioRouting()
        }

        // 3. Head-Unit Android 11/12 ADB Helper Commands
        addSectionHeader("HEAD-UNIT ANDROID 11/12 ADB COMMANDS")
        addAdbCopyRow("Grant Notification Listener", SystemDiagnostics.adbAllowListener(this))
        addAdbCopyRow("Set Default Home Activity", SystemDiagnostics.adbSetHome(this))

        // 4. Display, Region & Solar Theme
        addSectionHeader("DISPLAY, UNITS & SOLAR THEME")
        addActionRow("Unit System: ${prefs.unitSystem.label}", "SWITCH", true) {
            prefs.unitSystem = if (prefs.unitSystem == UnitSystem.METRIC) UnitSystem.IMPERIAL else UnitSystem.METRIC
            rebuildUi()
        }
        addActionRow("Theme Mode: ${prefs.themeMode.name}", "CYCLE", true) {
            val next = when (prefs.themeMode) {
                ThemeMode.NIGHT -> ThemeMode.DAY
                ThemeMode.DAY -> ThemeMode.ECLIPSE
                ThemeMode.ECLIPSE -> ThemeMode.NIGHT
            }
            prefs.themeMode = next
            rebuildUi()
        }
        addToggleRow("Offline NOAA Solar Auto Day/Night", prefs.autoSolarEnabled) {
            prefs.autoSolarEnabled = it
            rebuildUi()
        }
        addToggleRow("Auto-Swap Speed to Clock (>15s Stationary)", prefs.autoClockSwapEnabled) {
            prefs.autoClockSwapEnabled = it
            rebuildUi()
        }
        addToggleRow("Cold-Boot Welcome Chime & Banner", prefs.bootChimeEnabled) {
            prefs.bootChimeEnabled = it
            rebuildUi()
        }

        // 5. Vehicle Garage & Fuel
        addSectionHeader("VEHICLE GARAGE & FUEL")
        val modelLabel = prefs.customVehicleName.ifBlank { prefs.carBodyStyle.label }
        addActionRow("Customize Vehicle Garage ($modelLabel)", "GARAGE", true) {
            VehicleGarageDialog(
                context = this,
                themeMode = prefs.themeMode,
                prefs = prefs,
                onPickPhoto = {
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
                },
                onUpdated = { rebuildUi() }
            ).show()
        }
        addActionRow("Car Silhouette: ${prefs.carBodyStyle.label}", "CYCLE", true) {
            val styles = CarBodyStyle.entries
            prefs.carBodyStyle = styles[(prefs.carBodyStyle.ordinal + 1) % styles.size]
            rebuildUi()
        }
        addActionRow(String.format(Locale.US, "Paint Hex Color: #%06X", prefs.carColorHex and 0xFFFFFF), "EDIT", true) {
            promptColorHex()
        }
        addActionRow(
            if (prefs.carPhotoPath != null) "Custom Car Gallery Photo: ACTIVE" else "Custom Car Gallery Photo: NONE",
            if (prefs.carPhotoPath != null) "CLEAR" else "PICK",
            prefs.carPhotoPath != null
        ) {
            if (prefs.carPhotoPath != null) {
                prefs.carPhotoPath = null
                rebuildUi()
            } else {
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
        }
        addActionRow(
            String.format(Locale.US, "Fuel Tank Capacity: %.0f L  |  Currency: %s", prefs.tankCapacityLiters, prefs.currencyPrefix),
            "EDIT",
            true
        ) {
            promptTankAndCurrency()
        }
        val mapsDisplay = AppScanner.loadAppLabel(this, prefs.defaultMapsPackage) ?: prefs.defaultMapsPackage ?: "AUTO"
        addActionRow("Default Maps App: $mapsDisplay", "PICK", true) {
            AppPickerDialog(this, prefs.themeMode, "SELECT DEFAULT MAPS APP") { app ->
                prefs.defaultMapsPackage = app?.componentKey
                rebuildUi()
            }.show()
        }

        // 6. Driving Telemetry & SDVC
        addSectionHeader("DRIVING TELEMETRY & SDVC")
        addActionRow(
            "Overspeed Alert Limit: ${if (prefs.overspeedLimitKmh > 0) "${prefs.overspeedLimitKmh} KM/H" else "OFF"}",
            "CYCLE",
            prefs.overspeedLimitKmh > 0
        ) {
            val steps = listOf(0, 60, 80, 100, 120)
            val idx = steps.indexOf(prefs.overspeedLimitKmh)
            prefs.overspeedLimitKmh = steps[(idx + 1) % steps.size]
            rebuildUi()
        }
        addToggleRow("Overspeed Subtle Chime", prefs.overspeedChimeEnabled) {
            prefs.overspeedChimeEnabled = it
            rebuildUi()
        }
        addToggleRow(
            "Speed-Dependent Volume (SDVC +1@${prefs.sdvcBand1Kmh} / +2@${prefs.sdvcBand2Kmh})",
            prefs.sdvcEnabled
        ) {
            prefs.sdvcEnabled = it
            rebuildUi()
        }
        addToggleRow("Background Foreground Trip Service", prefs.tripServiceEnabled) {
            prefs.tripServiceEnabled = it
            rebuildUi()
        }

        // 7. Wireless CarPlay / Android Auto Handover
        addSectionHeader("CARPLAY / ANDROID AUTO HANDOVER")
        val projApps = AppScanner.findProjectionApps(this)
        val projDisplay = AppScanner.loadAppLabel(this, prefs.projectionPackage)
            ?: prefs.projectionPackage
            ?: (if (projApps.isNotEmpty()) "${projApps.size} DETECTED" else "NONE")
        addActionRow(
            "Receiver App: $projDisplay",
            "PICK",
            prefs.projectionPackage != null
        ) {
            AppPickerDialog(this, prefs.themeMode, "SELECT PROJECTION APP") { app ->
                prefs.projectionPackage = app?.componentKey
                rebuildUi()
            }.show()
        }
        addActionRow("Trigger Paired Phone MAC: ${prefs.projectionPhoneMac ?: "NOT SET"}", "SELECT BT", prefs.projectionPhoneMac != null) {
            pickPairedBluetoothDevice { mac ->
                prefs.projectionPhoneMac = mac
                rebuildUi()
            }
        }
        addToggleRow("Auto-Launch Projection on Phone BT Connect", prefs.projectionAutoLaunchEnabled) {
            prefs.projectionAutoLaunchEnabled = it
            rebuildUi()
        }

        // 8. Optional ELM327 OBD-II
        addSectionHeader("OBD-II (ELM327 BLUETOOTH SPP)")
        addToggleRow("Enable OBD-II Telemetry Strip (0 RAM when OFF)", prefs.obdEnabled) {
            prefs.obdEnabled = it
            rebuildUi()
        }
        addActionRow("ELM327 Dongle MAC: ${prefs.obdDeviceMac ?: "NOT PAIRED"}", "SELECT BT", prefs.obdDeviceMac != null) {
            pickPairedBluetoothDevice { mac ->
                prefs.obdDeviceMac = mac
                rebuildUi()
            }
        }
        if (prefs.obdEnabled && prefs.obdDeviceMac != null) {
            addActionRow("Diagnostic Trouble Codes (Mode 03)", "READ DTC", true) {
                val client = Obd2Client(this) {}
                client.readDtcsAsync(prefs.obdDeviceMac!!) { dtcs ->
                    mainHandler.post {
                        val msg = if (dtcs.isEmpty()) "0 DTCs FOUND" else "DTCs: ${dtcs.joinToString(", ")}"
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
            addActionRow("Clear Trouble Codes (Mode 04)", "CLEAR DTC", false) {
                val client = Obd2Client(this) {}
                client.clearDtcsAsync(prefs.obdDeviceMac!!) { ok ->
                    mainHandler.post {
                        Toast.makeText(this, if (ok) "DTCs CLEARED" else "OBD CLEAR FAILED", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        // 9. Updates
        addSectionHeader(if (BuildConfig.IS_PUBLIC_EDITION) "EDITION & UPDATES (F-DROID)" else "UPDATES (MANUAL ONLY)")
        val pkgInfo = try {
            packageManager.getPackageInfo(packageName, 0)
        } catch (_: Exception) {
            null
        }
        val versionName = pkgInfo?.versionName ?: "1.0.1"
        val versionCode = if (pkgInfo == null) {
            1
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode
        }
        if (BuildConfig.IS_PUBLIC_EDITION) {
            addActionRow("Cupola OS v$versionName (Open-Source F-Droid Edition)", "F-DROID", true) {
                Toast.makeText(this, "Updates are managed via F-Droid — zero background polling", Toast.LENGTH_SHORT).show()
            }
        } else {
            addActionRow("Cupola OS Eon v$versionName (Zero Background Polling)", "CHECK & INSTALL", true) {
                checkAndPromptSelfUpdate(versionCode, versionName)
            }
        }
    }

    private fun addSectionHeader(text: String) {
        val tv = TextView(this).apply {
            this.text = text
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
            setTextColor(palette.accentAmber)
            letterSpacing = 0.12f
            setPadding(0, dp(16), 0, dp(6))
        }
        contentCol.addView(tv)
    }

    private fun addActionRow(label: String, actionLabel: String, positive: Boolean, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = boxDrawable(palette.surface, palette.divider)
            setOnClickListener { onClick() }
        }
        val tv = TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setTextColor(palette.textPrimary)
            fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        }
        val badge = TextView(this).apply {
            text = actionLabel
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setTextColor(if (positive) palette.goodGreen else palette.accentAmber)
            background = boxDrawable(palette.bg, if (positive) palette.goodGreen else palette.accentAmber)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        row.addView(tv, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(10) })
        row.addView(badge, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)))
        contentCol.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun addToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
        addActionRow(label, if (checked) "ON" else "OFF", checked) { onToggle(!checked) }
    }

    private fun addAdbCopyRow(title: String, cmd: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = boxDrawable(palette.surface, palette.divider)
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(title, cmd))
                Toast.makeText(this@SettingsActivity, "Copied ADB command", Toast.LENGTH_SHORT).show()
            }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val t = TextView(this).apply {
            text = title
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(palette.textPrimary)
        }
        val c = TextView(this).apply {
            text = cmd
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f)
            setTextColor(palette.textMuted)
        }
        col.addView(t)
        col.addView(c)
        val copyBtn = makeBtn("COPY", palette.divider)
        row.addView(col, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(10) })
        row.addView(copyBtn, LinearLayout.LayoutParams(dp(84), dp(44)))
        contentCol.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun promptColorHex() {
        val et = EditText(this).apply {
            setText(String.format(Locale.US, "#%06X", prefs.carColorHex and 0xFFFFFF))
        }
        AlertDialog.Builder(this)
            .setTitle("Car Paint Hex Color (e.g. #F59E0B)")
            .setView(et)
            .setPositiveButton("SAVE") { _, _ ->
                try {
                    prefs.carColorHex = Color.parseColor(et.text.toString().trim())
                    rebuildUi()
                } catch (_: Exception) {
                    Toast.makeText(this, "Invalid hex color", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun promptTankAndCurrency() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val tankEt = EditText(this).apply {
            hint = "Tank Liters (e.g. 45)"
            setText(prefs.tankCapacityLiters.roundToInt().toString())
        }
        val currEt = EditText(this).apply {
            hint = "Currency (e.g. Rs, $, EUR)"
            setText(prefs.currencyPrefix)
        }
        box.addView(tankEt)
        box.addView(currEt)
        AlertDialog.Builder(this)
            .setTitle("Fuel Tank & Currency")
            .setView(box)
            .setPositiveButton("SAVE") { _, _ ->
                tankEt.text.toString().toDoubleOrNull()?.let { prefs.tankCapacityLiters = it }
                val c = currEt.text.toString().trim()
                if (c.isNotEmpty()) prefs.currencyPrefix = c
                rebuildUi()
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun pickPairedBluetoothDevice(onPicked: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "Grant Bluetooth permission first", Toast.LENGTH_SHORT).show()
            return
        }
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val bonded = try {
            bm?.adapter?.bondedDevices?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
        if (bonded.isEmpty()) {
            Toast.makeText(this, "No paired Bluetooth devices found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = bonded.map { "${it.name ?: "Device"} (${it.address})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Select Paired Bluetooth Device")
            .setItems(labels) { _, which -> onPicked(bonded[which].address) }
            .setNeutralButton("CLEAR") { _, _ -> onPicked(null) }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun importCarPhoto(uri: Uri) {
        try {
            val dst = File(filesDir, "car_photo.jpg")
            contentResolver.openInputStream(uri)?.use { inp ->
                val raw = BitmapFactory.decodeStream(inp) ?: return
                val scale = minOf(480f / raw.width, 270f / raw.height, 1f)
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).roundToInt().coerceAtLeast(1),
                    (raw.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
                FileOutputStream(dst).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 85, out) }
                scaled.recycle()
                if (raw !== scaled) raw.recycle()
                prefs.carPhotoPath = dst.absolutePath
                rebuildUi()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to load selected image", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkAndPromptSelfUpdate(currentVersionCode: Int, currentVersionName: String) {
        val baseUrl = BuildConfig.SELF_UPDATE_URL.trim()
        Toast.makeText(this, "Checking for updates...", Toast.LENGTH_SHORT).show()
        ioExecutor.execute {
            val res = if (baseUrl.isNotEmpty()) {
                UpdateChecker.checkPersonalUpdate(baseUrl, currentVersionCode, currentVersionName)
            } else {
                UpdateChecker.checkLatestRelease(currentVersionName)
            }
            mainHandler.post {
                val meta = res.metadata
                if (res.success && res.updateAvailable && meta != null && !res.releaseUrl.isNullOrBlank()) {
                    val kb = if (meta.sizeBytes > 0L) (meta.sizeBytes + 1023L) / 1024L else 0L
                    val details = buildString {
                        append("New version: v${meta.versionName} (build ${meta.versionCode})\n")
                        if (kb > 0L) append("Size: $kb KB\n")
                        append("SHA-256: ${meta.sha256.take(16)}...\n")
                        if (meta.notes.isNotBlank()) append("\n${meta.notes}")
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Update Available — v${meta.versionName}")
                        .setMessage(details)
                        .setPositiveButton("DOWNLOAD & INSTALL") { _, _ ->
                            downloadAndInstallUpdate(res.releaseUrl, meta.sha256)
                        }
                        .setNegativeButton("LATER", null)
                        .show()
                } else {
                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun downloadAndInstallUpdate(apkUrl: String, expectedSha256: String) {
        Toast.makeText(this, "Downloading & verifying SHA-256...", Toast.LENGTH_SHORT).show()
        ioExecutor.execute {
            val dl = UpdateChecker.downloadAndVerifyApk(this, apkUrl, expectedSha256)
            mainHandler.post {
                dl.onSuccess {
                    val launched = UpdateChecker.launchApkInstaller(this)
                    if (!launched) {
                        Toast.makeText(
                            this,
                            "Enable 'Install unknown apps' for Cupola OS, then tap CHECK & INSTALL again",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.onFailure { err ->
                    Toast.makeText(this, "Update failed: ${err.message ?: "error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun resetAudioRouting() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.mode = AudioManager.MODE_NORMAL
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (cur == 0 && max > 0) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * 3 / 10).coerceAtLeast(1), 0)
            }
            Toast.makeText(this, "Audio reset to MODE_NORMAL & media unmuted", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to reset audio routing", Toast.LENGTH_SHORT).show()
        }
    }

    private fun safeStartActivity(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Blocked by OEM ROM — use ADB helper below", Toast.LENGTH_LONG).show()
        }
    }

    private fun makeBtn(label: String, strokeColor: Int): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
        setTextColor(palette.textPrimary)
        background = boxDrawable(palette.surfaceAlt, strokeColor)
    }

    private fun hDivider(): View = View(this).apply {
        setBackgroundColor(palette.divider)
        layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun boxDrawable(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(2).toFloat()
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()

    companion object {
        private const val REQ_PERM = 201
        private const val REQ_PICK_CAR_PHOTO = 202
    }
}
