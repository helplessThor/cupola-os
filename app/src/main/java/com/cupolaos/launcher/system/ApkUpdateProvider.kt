package com.cupolaos.launcher.system

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Pure-Android zero-dependency ContentProvider serving only the single verified self-update APK
 * file (<cacheDir>/updates/cupola-update.apk) to Android's PackageInstaller.
 * Registered exclusively in the Personal flavor manifest (zero presence in F-Droid public APK).
 */
class ApkUpdateProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? =
        if (uri.path == APK_URI_PATH) APK_MIME_TYPE else null

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (uri.path != APK_URI_PATH) return null
        val ctx = context ?: return null
        val file = targetApkFile(ctx)
        if (!file.exists()) return null

        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols, 1)
        val row = Array<Any?>(cols.size) { idx ->
            when (cols[idx]) {
                OpenableColumns.DISPLAY_NAME -> APK_FILENAME
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.path != APK_URI_PATH) {
            throw FileNotFoundException("Unsupported update path")
        }
        if (mode != "r") {
            throw SecurityException("Read-only update provider")
        }
        val ctx = context ?: throw FileNotFoundException("No context")
        val file = targetApkFile(ctx)
        if (!file.exists() || !file.isFile) {
            throw FileNotFoundException("Update APK not staged")
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val APK_FILENAME = "cupola-update.apk"
        private const val APK_URI_PATH = "/$APK_FILENAME"

        fun targetApkFile(context: Context): File {
            val dir = File(context.cacheDir, "updates")
            if (!dir.exists()) dir.mkdirs()
            return File(dir, APK_FILENAME)
        }

        fun contentUri(context: Context): Uri =
            Uri.parse("content://${context.packageName}.updateprovider$APK_URI_PATH")
    }
}
