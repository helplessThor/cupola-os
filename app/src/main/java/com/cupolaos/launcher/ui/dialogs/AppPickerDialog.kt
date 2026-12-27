package com.cupolaos.launcher.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.view.Window
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.cupolaos.launcher.system.AppScanner
import com.cupolaos.launcher.system.LaunchableApp
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import kotlin.math.roundToInt

/**
 * Pure Dialog app picker exposing both standard launcher apps and hidden OEM head-unit packages
 * (ZLink, TLink, CarLink, AutoKit, Radio, DSP EQ, Canbus, Settings).
 */
class AppPickerDialog(
    context: Context,
    themeMode: ThemeMode,
    private val titleText: String,
    private val allowClear: Boolean = true,
    private val onSelected: (LaunchableApp?) -> Unit
) : Dialog(context) {

    private val density = context.resources.displayMetrics.density
    private val palette = ThemeTokens.paletteFor(themeMode)
    private var allApps: List<LaunchableApp> = emptyList()
    private var oemOnly = false
    private var query = ""
    private val listContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        allApps = AppScanner.scanApps(context)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        // Header
        val header = TextView(context).apply {
            text = titleText.uppercase()
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.08f
        }
        root.addView(header)

        // Filter tabs: ALL APPS | OEM / HEAD UNIT | CLEAR
        val tabRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val allTab = makeBtn("ALL APPS (${allApps.size})")
        val oemCount = allApps.count { it.isOemHeadUnit }
        val oemTab = makeBtn("OEM / HEAD UNIT ($oemCount)")
        allTab.setOnClickListener {
            oemOnly = false
            updateTabStyles(allTab, oemTab)
            renderList()
        }
        oemTab.setOnClickListener {
            oemOnly = true
            updateTabStyles(allTab, oemTab)
            renderList()
        }
        updateTabStyles(allTab, oemTab)
        tabRow.addView(allTab, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(8) })
        tabRow.addView(oemTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        if (allowClear) {
            val clearBtn = makeBtn("CLEAR").apply {
                setTextColor(palette.alertRed)
                setOnClickListener {
                    onSelected(null)
                    dismiss()
                }
            }
            tabRow.addView(clearBtn, LinearLayout.LayoutParams(dp(96), dp(52)).apply { leftMargin = dp(8) })
        }
        root.addView(tabRow)

        // Search input
        val search = EditText(context).apply {
            hint = "Filter by app or package name..."
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = boxDrawable(palette.surface, palette.divider)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString()?.trim()?.lowercase() ?: ""
                    renderList()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(search, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(10) })

        val scroll = ScrollView(context).apply {
            addView(listContainer)
        }
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.72f).roundToInt(), (dm.heightPixels * 0.84f).roundToInt())
        renderList()
    }

    private fun updateTabStyles(allTab: TextView, oemTab: TextView) {
        allTab.background = boxDrawable(if (!oemOnly) palette.surfaceAlt else palette.surface, if (!oemOnly) palette.accentAmber else palette.divider)
        oemTab.background = boxDrawable(if (oemOnly) palette.surfaceAlt else palette.surface, if (oemOnly) palette.accentAmber else palette.divider)
    }

    private fun renderList() {
        listContainer.removeAllViews()
        val filtered = allApps.filter { app ->
            (!oemOnly || app.isOemHeadUnit) &&
                (query.isEmpty() || app.label.lowercase().contains(query) || app.packageName.lowercase().contains(query))
        }
        if (filtered.isEmpty()) {
            val empty = TextView(context).apply {
                text = "NO MATCHING PACKAGES"
                setTextColor(palette.textMuted)
                setPadding(dp(12), dp(24), dp(12), dp(24))
                gravity = Gravity.CENTER
            }
            listContainer.addView(empty)
            return
        }
        for (app in filtered) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = boxDrawable(palette.surface, palette.divider)
                setOnClickListener {
                    onSelected(app)
                    dismiss()
                }
            }
            val badge = when {
                app.isProjection -> " [CARPLAY / AA]"
                app.isOemHeadUnit -> " [OEM]"
                else -> ""
            }
            val nameTv = TextView(context).apply {
                text = app.label + badge
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                setTextColor(if (app.isProjection) palette.accentAmber else palette.textPrimary)
            }
            val pkgTv = TextView(context).apply {
                text = app.packageName
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                setTextColor(palette.textMuted)
            }
            row.addView(nameTv)
            row.addView(pkgTv)
            listContainer.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })
        }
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
