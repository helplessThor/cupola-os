package com.cupolaos.launcher.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class LaunchableApp(
    val packageName: String,
    val label: String,
    val isOemHeadUnit: Boolean,
    val isProjection: Boolean
)

/**
 * Discovers both standard LAUNCHER apps and hidden aftermarket head-unit system packages
 * (ZLink, TLink, CarLink, AutoKit, OpenHeadUnit, Radio, DSP EQ, BT Music, Canbus, DVR).
 */
object AppScanner {
    private val PROJECTION_KEYWORDS = listOf(
        "zlink", "tlink", "carlink", "autokit", "openheadunit", "headunit", "headunitreloaded", "hur", "carplay", "androidauto"
    )

    private val OEM_HEAD_UNIT_KEYWORDS = PROJECTION_KEYWORDS + listOf(
        "radio", "fmradio", "dab", "dsp", "equalizer", "eq", "btmusic", "bluetooth",
        "canbus", "dvr", "aux", "carsettings", "vehicle", "steering", "swc", "settings",
        "osmand", "organicmaps", "waze", "mappls", "mapmyindia", "sygic", "here", "poweramp"
    )

    fun scanApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val seen = LinkedHashMap<String, LaunchableApp>()
        val selfPkg = context.packageName

        // 1. Standard launcher activities
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (_: Exception) {
            emptyList()
        }
        for (ri in activities) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == selfPkg) continue
            val label = try {
                ri.loadLabel(pm).toString().ifBlank { pkg }
            } catch (_: Exception) {
                pkg
            }
            val lower = (pkg + " " + label).lowercase()
            val isProj = PROJECTION_KEYWORDS.any { lower.contains(it) }
            val isOem = isProj || OEM_HEAD_UNIT_KEYWORDS.any { lower.contains(it) }
            seen[pkg] = LaunchableApp(pkg, label, isOem, isProj)
        }

        // 2. Hidden OEM head-unit packages that omit CATEGORY_LAUNCHER
        val installed = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            emptyList()
        }
        for (ai in installed) {
            val pkg = ai.packageName ?: continue
            if (pkg == selfPkg || seen.containsKey(pkg)) continue
            val label = try {
                pm.getApplicationLabel(ai).toString().ifBlank { pkg }
            } catch (_: Exception) {
                pkg
            }
            val lower = (pkg + " " + label).lowercase()
            val isProj = PROJECTION_KEYWORDS.any { lower.contains(it) }
            val isOem = isProj || OEM_HEAD_UNIT_KEYWORDS.any { lower.contains(it) }
            if (isOem && pm.getLaunchIntentForPackage(pkg) != null) {
                seen[pkg] = LaunchableApp(pkg, label, isOemHeadUnit = true, isProjection = isProj)
            }
        }

        return seen.values.sortedWith(compareByDescending<LaunchableApp> { it.isProjection }.thenBy { it.label.lowercase() })
    }

    fun findProjectionApps(context: Context): List<LaunchableApp> =
        scanApps(context).filter { it.isProjection }

    fun loadAppLabel(context: Context, packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return try {
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(ai).toString().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun loadAppIcon(context: Context, packageName: String?): Drawable? {
        if (packageName.isNullOrBlank()) return null
        return try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: Exception) {
            null
        }
    }

    fun launchPackage(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
