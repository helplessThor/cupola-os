package com.cupolaos.launcher.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class LaunchableApp(
    val packageName: String,
    val label: String,
    val isOemHeadUnit: Boolean,
    val isProjection: Boolean,
    val activityName: String? = null
) {
    val componentKey: String
        get() = if (activityName.isNullOrBlank()) packageName else "$packageName/$activityName"
}

/**
 * Discovers both standard LAUNCHER activities (preserving multiple distinct activities inside
 * a single OEM package, such as Bluetooth Dialer vs BT Music) and hidden aftermarket head-unit
 * system packages (ZLink, TLink, CarLink, AutoKit, OpenHeadUnit, Radio, DSP EQ, Canbus, DVR).
 */
object AppScanner {
    private val PROJECTION_KEYWORDS = listOf(
        "zlink", "tlink", "carlink", "autokit", "openheadunit", "headunit", "headunitreloaded", "hur", "carplay", "androidauto"
    )

    private val OEM_HEAD_UNIT_KEYWORDS = PROJECTION_KEYWORDS + listOf(
        "radio", "fmradio", "dab", "dsp", "equalizer", "eq", "btmusic", "a2dp", "bluetooth",
        "canbus", "dvr", "aux", "carsettings", "vehicle", "steering", "swc", "settings",
        "osmand", "organicmaps", "waze", "mappls", "mapmyindia", "sygic", "here", "poweramp"
    )

    /**
     * Parses a stored component key ("com.pkg/com.pkg.Activity") or legacy package name ("com.pkg")
     * into (packageName, activityName?). Returns null for blank or malformed values.
     */
    fun parseComponentKey(target: String?): Pair<String, String?>? {
        val raw = target?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val slash = raw.indexOf('/')
        if (slash < 0) return raw to null
        val pkg = raw.substring(0, slash).trim()
        val cls = raw.substring(slash + 1).trim()
        if (pkg.isEmpty()) return null
        if (cls.isEmpty()) return pkg to null
        val resolvedCls = if (cls.startsWith(".")) pkg + cls else cls
        return pkg to resolvedCls
    }

    fun scanApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val seen = LinkedHashMap<String, LaunchableApp>()
        val coveredPackages = HashSet<String>()
        val selfPkg = context.packageName

        // 1. Standard launcher activities — keyed by "pkg/activity" so multi-activity OEM
        // packages (e.g. Bluetooth Dialer + BT Music in the same APK) stay separate and launch
        // their exact ComponentName.
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (_: Exception) {
            emptyList()
        }
        for (ri in activities) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            val cls = ai.name ?: continue
            if (pkg == selfPkg) continue
            coveredPackages.add(pkg)
            val key = "$pkg/$cls"
            if (seen.containsKey(key)) continue
            val label = try {
                ri.loadLabel(pm).toString().ifBlank { pkg }
            } catch (_: Exception) {
                pkg
            }
            val lower = "$pkg $cls $label".lowercase()
            val isProj = PROJECTION_KEYWORDS.any { lower.contains(it) }
            val isOem = isProj || OEM_HEAD_UNIT_KEYWORDS.any { lower.contains(it) }
            seen[key] = LaunchableApp(
                packageName = pkg,
                label = label,
                isOemHeadUnit = isOem,
                isProjection = isProj,
                activityName = cls
            )
        }

        // 2. Hidden OEM head-unit packages that omit CATEGORY_LAUNCHER completely
        val installed = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            emptyList()
        }
        for (ai in installed) {
            val pkg = ai.packageName ?: continue
            if (pkg == selfPkg || coveredPackages.contains(pkg) || seen.containsKey(pkg)) continue
            val label = try {
                pm.getApplicationLabel(ai).toString().ifBlank { pkg }
            } catch (_: Exception) {
                pkg
            }
            val lower = "$pkg $label".lowercase()
            val isProj = PROJECTION_KEYWORDS.any { lower.contains(it) }
            val isOem = isProj || OEM_HEAD_UNIT_KEYWORDS.any { lower.contains(it) }
            if (isOem && pm.getLaunchIntentForPackage(pkg) != null) {
                seen[pkg] = LaunchableApp(
                    packageName = pkg,
                    label = label,
                    isOemHeadUnit = true,
                    isProjection = isProj,
                    activityName = null
                )
            }
        }

        return seen.values.sortedWith(
            compareByDescending<LaunchableApp> { it.isProjection }
                .thenBy { it.label.lowercase() }
                .thenBy { it.componentKey }
        )
    }

    fun findProjectionApps(context: Context): List<LaunchableApp> =
        scanApps(context).filter { it.isProjection }

    fun loadAppLabel(context: Context, target: String?): String? {
        val (pkg, cls) = parseComponentKey(target) ?: return null
        val pm = context.packageManager
        if (cls != null) {
            try {
                val label = pm.getActivityInfo(ComponentName(pkg, cls), 0).loadLabel(pm).toString()
                if (label.isNotBlank()) return label
            } catch (_: Exception) {
            }
        }
        return try {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun loadAppIcon(context: Context, target: String?): Drawable? {
        val (pkg, cls) = parseComponentKey(target) ?: return null
        val pm = context.packageManager
        if (cls != null) {
            try {
                return pm.getActivityIcon(ComponentName(pkg, cls))
            } catch (_: Exception) {
            }
        }
        return try {
            pm.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    fun launchPackage(context: Context, target: String?): Boolean {
        val (pkg, cls) = parseComponentKey(target) ?: return false
        if (cls != null) {
            try {
                val explicit = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(pkg, cls)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                context.startActivity(explicit)
                return true
            } catch (_: Exception) {
                // Fall through to package-level launch intent if component changed
            }
        }
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
