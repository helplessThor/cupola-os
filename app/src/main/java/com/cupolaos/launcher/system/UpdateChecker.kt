package com.cupolaos.launcher.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class UpdateMetadata(
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: String
)

data class ReleaseCheckResult(
    val success: Boolean,
    val latestTag: String?,
    val releaseUrl: String?,
    val message: String,
    val updateAvailable: Boolean = false,
    val metadata: UpdateMetadata? = null
)

/**
 * Manual-only update checker & verified APK downloader (never auto-polls in background).
 * Public F-Droid builds do not invoke the personal OTA endpoint.
 */
object UpdateChecker {
    private const val RELEASES_API = "https://api.github.com/repos/helplessThor/cupola-os/releases/latest"
    private const val MAX_APK_BYTES = 20L * 1024L * 1024L

    fun parseMetadataJson(rawJson: String): UpdateMetadata? {
        return try {
            val json = JSONObject(rawJson)
            val vCode = json.optInt("versionCode", -1)
            val vName = json.optString("versionName", "").trim()
            val sha = json.optString("sha256", "").trim().lowercase(Locale.US)
            val size = json.optLong("sizeBytes", 0L)
            val notes = json.optString("notes", "").trim()
            if (vCode <= 0 || vName.isEmpty() || !isValidSha256Hex(sha)) {
                null
            } else {
                UpdateMetadata(
                    versionCode = vCode,
                    versionName = vName,
                    sha256 = sha,
                    sizeBytes = size.coerceAtLeast(0L),
                    notes = notes
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isUpdateAvailable(currentVersionCode: Int, remote: UpdateMetadata): Boolean =
        remote.versionCode > currentVersionCode

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    fun checkPersonalUpdate(
        baseUrl: String,
        currentVersionCode: Int,
        currentVersionName: String
    ): ReleaseCheckResult {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) {
            return ReleaseCheckResult(false, null, null, "SELF-UPDATE URL NOT CONFIGURED")
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$cleanBase/meta").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "CupolaOS/$currentVersionName")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                return ReleaseCheckResult(false, null, null, "HTTP ${conn.responseCode} — UPDATE METADATA UNAVAILABLE")
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val meta = parseMetadataJson(body)
                ?: return ReleaseCheckResult(false, null, null, "INVALID UPDATE METADATA")

            val available = isUpdateAvailable(currentVersionCode, meta)
            if (available) {
                ReleaseCheckResult(
                    success = true,
                    latestTag = "v${meta.versionName}",
                    releaseUrl = cleanBase,
                    message = "UPDATE AVAILABLE: v${meta.versionName}",
                    updateAvailable = true,
                    metadata = meta
                )
            } else {
                ReleaseCheckResult(
                    success = true,
                    latestTag = "v${meta.versionName}",
                    releaseUrl = cleanBase,
                    message = "UP TO DATE (v$currentVersionName)",
                    updateAvailable = false,
                    metadata = meta
                )
            }
        } catch (_: Exception) {
            ReleaseCheckResult(false, null, null, "OFFLINE OR UNREACHABLE")
        } finally {
            conn?.disconnect()
        }
    }

    fun downloadAndVerifyApk(
        context: Context,
        apkUrl: String,
        expectedSha256: String
    ): Result<File> {
        if (!isValidSha256Hex(expectedSha256.trim().lowercase(Locale.US))) {
            return Result.failure(IllegalArgumentException("Invalid expected SHA-256"))
        }
        val dst = ApkUpdateProvider.targetApkFile(context)
        val tmp = File(dst.parentFile, "${dst.name}.tmp")
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 30_000
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                return Result.failure(IllegalStateException("HTTP ${conn.responseCode} downloading APK"))
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            conn.inputStream.use { inp ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = inp.read(buf)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_APK_BYTES) {
                            throw IllegalStateException("APK exceeds 20 MB safety limit")
                        }
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }
            }

            val actualSha = buildString(64) {
                for (b in digest.digest()) {
                    append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
                }
            }
            if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                tmp.delete()
                return Result.failure(SecurityException("SHA-256 mismatch — aborted install"))
            }

            if (dst.exists()) dst.delete()
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            Result.success(dst)
        } catch (e: Exception) {
            tmp.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Launches Android's native PackageInstaller for the staged update APK.
     * Returns false if Install Unknown Apps permission must be enabled first (opens Settings).
     */
    fun launchApkInstaller(context: Context): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            try {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
            } catch (_: Exception) {
            }
            return false
        }
        return try {
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(ApkUpdateProvider.contentUri(context), ApkUpdateProvider.APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun checkLatestRelease(currentVersion: String): ReleaseCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CupolaOS/$currentVersion")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                return ReleaseCheckResult(false, null, null, "HTTP ${conn.responseCode} — NO RELEASE FOUND")
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val htmlUrl = json.optString("html_url", "").trim().takeIf { it.isNotBlank() }
            if (tag.isBlank()) {
                ReleaseCheckResult(false, null, null, "INVALID RELEASE METADATA")
            } else if (tag.removePrefix("v") == currentVersion.removePrefix("v")) {
                ReleaseCheckResult(true, tag, htmlUrl, "UP TO DATE ($tag)", updateAvailable = false)
            } else {
                ReleaseCheckResult(true, tag, htmlUrl, "UPDATE AVAILABLE: $tag", updateAvailable = true)
            }
        } catch (_: Exception) {
            ReleaseCheckResult(false, null, null, "OFFLINE OR UNREACHABLE")
        } finally {
            conn?.disconnect()
        }
    }

    private fun isValidSha256Hex(value: String): Boolean {
        if (value.length != 64) return false
        for (ch in value) {
            if (ch !in '0'..'9' && ch !in 'a'..'f') return false
        }
        return true
    }
}
