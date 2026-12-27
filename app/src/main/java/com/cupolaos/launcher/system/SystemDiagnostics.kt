package com.cupolaos.launcher.system

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import java.io.File
import java.util.Locale

data class PermissionStatus(
    val locationGranted: Boolean,
    val notificationAccessGranted: Boolean,
    val isDefaultHome: Boolean,
    val bluetoothGranted: Boolean,
    val installUnknownAppsGranted: Boolean
)

data class DeviceHealth(
    val availRamMb: Long,
    val totalRamMb: Long,
    val thermalCelsius: Float?
)

object SystemDiagnostics {
    fun adbAllowListener(context: Context): String =
        "adb shell cmd notification allow_listener ${context.packageName}/com.cupolaos.launcher.media.MediaAccessService"

    fun adbSetHome(context: Context): String =
        "adb shell cmd package set-home-activity ${context.packageName}/com.cupolaos.launcher.ui.HomeActivity"

    fun checkPermissions(context: Context): PermissionStatus {
        val loc = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        val enabledListeners = try {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        } catch (_: Exception) {
            ""
        }
        val notif = enabledListeners.contains(context.packageName)

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolvedHome = try {
            context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }
        val isHome = resolvedHome == context.packageName

        val bt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val installUnknown = try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: Exception) {
            false
        }

        return PermissionStatus(
            locationGranted = loc,
            notificationAccessGranted = notif,
            isDefaultHome = isHome,
            bluetoothGranted = bt,
            installUnknownAppsGranted = installUnknown
        )
    }

    fun readDeviceHealth(context: Context): DeviceHealth {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(mi)
        }
        val availMb = mi.availMem / (1024L * 1024L)
        val totalMb = mi.totalMem / (1024L * 1024L)
        return DeviceHealth(availMb, totalMb, readThermalCelsius())
    }

    fun readThermalCelsius(): Float? {
        return try {
            val dir = File("/sys/class/thermal")
            if (!dir.exists() || !dir.isDirectory) return null
            val zones = dir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
            var maxTemp: Float? = null
            for (z in zones) {
                val tempFile = File(z, "temp")
                if (!tempFile.canRead()) continue
                val raw = tempFile.readText().trim().toFloatOrNull() ?: continue
                val c = if (raw > 200f) raw / 1000f else raw
                if (c in 5f..125f) {
                    if (maxTemp == null || c > maxTemp) maxTemp = c
                }
            }
            maxTemp
        } catch (_: Exception) {
            null
        }
    }

    fun trimMemorySafely(): String {
        Runtime.getRuntime().gc()
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
        return String.format(Locale.US, "APP HEAP %.1f MB", usedMb)
    }
}
