package com.cupolaos.launcher.system

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseCheckResult(
    val success: Boolean,
    val latestTag: String?,
    val releaseUrl: String?,
    val message: String
)

/**
 * Manual-only GitHub Releases update checker (never auto-polls in background).
 */
object UpdateChecker {
    private const val RELEASES_API = "https://api.github.com/repos/cupolaos/cupola-launcher/releases/latest"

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
                ReleaseCheckResult(true, tag, htmlUrl, "UP TO DATE ($tag)")
            } else {
                ReleaseCheckResult(true, tag, htmlUrl, "UPDATE AVAILABLE: $tag")
            }
        } catch (_: Exception) {
            ReleaseCheckResult(false, null, null, "OFFLINE OR UNREACHABLE")
        } finally {
            conn?.disconnect()
        }
    }
}
