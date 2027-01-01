package com.cupolaos.launcher.ui.dialogs

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.cupolaos.launcher.R
import com.cupolaos.launcher.system.AppScanner
import com.cupolaos.launcher.system.LaunchableApp
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Full-grid All Apps Drawer for aftermarket Android head units and phones.
 * Pure android.app.Dialog — zero AndroidX/Compose/Material overhead.
 * Supports ALL APPS and OEM / HEAD UNIT filtering, search, tap-to-launch,
 * and long-press to pin directly to Dock Slots 1-4 or inspect App Info.
 */
class AllAppsDialog(
    context: Context,
    themeMode: ThemeMode,
    private val onLaunch: (LaunchableApp) -> Unit,
    private val onPinToDock: (slotIndex: Int, app: LaunchableApp) -> Unit
) : Dialog(context) {

    private val density = context.resources.displayMetrics.density
    private val palette = ThemeTokens.paletteFor(themeMode)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var allApps: List<LaunchableApp> = emptyList()
    private var loaded = false
    private var oemOnly = false
    private var query = ""

    private val allTab: TextView
    private val oemTab: TextView
    private val gridContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        // Top header row: ALL APPS + CLOSE
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(context).apply {
            text = "ALL APPS"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.10f
        }
        val hintTv = TextView(context).apply {
            text = "TAP TO LAUNCH  //  LONG-PRESS TO PIN"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f)
            setTextColor(palette.textMuted)
            letterSpacing = 0.06f
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleTv)
            addView(hintTv)
        }
        val closeBtn = makeBtn("CLOSE").apply {
            minimumWidth = dp(88)
            minimumHeight = dp(52)
            setTextColor(palette.accentAmber)
            setOnClickListener { dismiss() }
        }
        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(dp(96), dp(52)))
        root.addView(headerRow)

        // Filter tabs: ALL APPS (N) | OEM / HEAD UNIT (M)
        val tabRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        allTab = makeBtn("ALL APPS")
        oemTab = makeBtn("OEM / HEAD UNIT")
        allTab.setOnClickListener {
            oemOnly = false
            updateTabStyles()
            renderGrid()
        }
        oemTab.setOnClickListener {
            oemOnly = true
            updateTabStyles()
            renderGrid()
        }
        updateTabStyles()
        tabRow.addView(allTab, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(8) })
        tabRow.addView(oemTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(tabRow)

        // Search filter
        val search = EditText(context).apply {
            hint = "Search apps or packages..."
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
            isSingleLine = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = boxDrawable(palette.surface, palette.divider)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString()?.trim()?.lowercase(Locale.US) ?: ""
                    renderGrid()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(search, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(10) })

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(gridContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        val dm = context.resources.displayMetrics
        val portrait = dm.widthPixels < dm.heightPixels
        val wFrac = if (portrait) 0.94f else 0.88f
        window?.setLayout((dm.widthPixels * wFrac).roundToInt(), (dm.heightPixels * 0.86f).roundToInt())

        setOnDismissListener { executor.shutdownNow() }

        renderStatusMessage("SCANNING APPS...")
        loadAppsAsync()
    }

    private fun loadAppsAsync() {
        executor.execute {
            val scanned = AppScanner.scanApps(context)
            mainHandler.post {
                if (!isShowing) return@post
                allApps = scanned
                loaded = true
                val oemCount = scanned.count { it.isOemHeadUnit }
                allTab.text = "ALL APPS (${scanned.size})"
                oemTab.text = "OEM / HEAD UNIT ($oemCount)"
                renderGrid()
            }
        }
    }

    private fun updateTabStyles() {
        allTab.background = boxDrawable(
            if (!oemOnly) palette.surfaceAlt else palette.surface,
            if (!oemOnly) palette.accentAmber else palette.divider
        )
        oemTab.background = boxDrawable(
            if (oemOnly) palette.surfaceAlt else palette.surface,
            if (oemOnly) palette.accentAmber else palette.divider
        )
    }

    private fun resolveColumnCount(): Int {
        val dm = context.resources.displayMetrics
        val widthDp = dm.widthPixels / density
        return when {
            dm.widthPixels < dm.heightPixels -> 3
            widthDp >= 1400f -> 5
            else -> 4
        }
    }

    private fun renderStatusMessage(msg: String) {
        gridContainer.removeAllViews()
        val tv = TextView(context).apply {
            text = msg
            setTextColor(palette.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(36), dp(12), dp(36))
        }
        gridContainer.addView(tv, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun renderGrid() {
        if (!loaded) return
        val filtered = allApps.filter { app ->
            (!oemOnly || app.isOemHeadUnit) &&
                (query.isEmpty() ||
                    app.label.lowercase(Locale.US).contains(query) ||
                    app.packageName.lowercase(Locale.US).contains(query))
        }
        if (filtered.isEmpty()) {
            renderStatusMessage("NO MATCHING APPS")
            return
        }

        gridContainer.removeAllViews()
        val cols = resolveColumnCount()
        var idx = 0
        while (idx < filtered.size) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (c in 0 until cols) {
                val lp = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (c < cols - 1) rightMargin = dp(8)
                }
                if (idx < filtered.size) {
                    row.addView(buildAppTile(filtered[idx]), lp)
                    idx++
                } else {
                    row.addView(View(context), lp)
                }
            }
            gridContainer.addView(
                row,
                LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            )
        }
    }

    private fun buildAppTile(app: LaunchableApp): View {
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(96)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = boxDrawable(
                palette.surface,
                if (app.isProjection) palette.accentAmber else palette.divider
            )
            setOnClickListener {
                onLaunch(app)
                dismiss()
            }
            setOnLongClickListener {
                showTileActions(app)
                true
            }
        }

        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            val drawable = AppScanner.loadAppIcon(context, app.componentKey)
            if (drawable != null) {
                setImageDrawable(drawable)
            } else {
                setImageResource(R.drawable.ic_apps)
                setColorFilter(palette.textMuted)
            }
        }
        tile.addView(iconView, LinearLayout.LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(6) })

        val nameTv = TextView(context).apply {
            text = app.label
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER_HORIZONTAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        tile.addView(nameTv, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        if (app.isProjection || app.isOemHeadUnit) {
            val badgeTv = TextView(context).apply {
                text = if (app.isProjection) "CARPLAY / AA" else "OEM"
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
                letterSpacing = 0.08f
                setTextColor(if (app.isProjection) palette.accentAmber else palette.textMuted)
                gravity = Gravity.CENTER_HORIZONTAL
                maxLines = 1
            }
            tile.addView(
                badgeTv,
                LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                }
            )
        }
        return tile
    }

    private fun showTileActions(app: LaunchableApp) {
        val items = arrayOf(
            "Pin to Dock Slot 1",
            "Pin to Dock Slot 2",
            "Pin to Dock Slot 3",
            "Pin to Dock Slot 4",
            "App Info"
        )
        AlertDialog.Builder(context)
            .setTitle(app.label)
            .setItems(items) { _, which ->
                if (which in 0..3) {
                    onPinToDock(which, app)
                    Toast.makeText(context, "Pinned ${app.label} to Dock Slot ${which + 1}", Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", app.packageName, null)
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(context, "Unable to open App Info", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun makeBtn(label: String): TextView = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
        setTextColor(palette.textPrimary)
        background = boxDrawable(palette.surface, palette.divider)
    }

    private fun boxDrawable(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(2).toFloat()
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
}
