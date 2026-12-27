package com.cupolaos.launcher.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams
import android.view.Window
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Interactive Vehicle Garage dialog allowing users to add their own vehicle model name,
 * pick from 5 3D-ish body styles, choose automotive paint swatches or custom hex color,
 * or import a custom photo/PNG silhouette from gallery.
 */
class VehicleGarageDialog(
    context: Context,
    themeMode: ThemeMode,
    private val prefs: PrefsStore,
    private val onPickPhoto: () -> Unit,
    private val onUpdated: () -> Unit
) : Dialog(context) {

    private val density = context.resources.displayMetrics.density
    private val palette = ThemeTokens.paletteFor(themeMode)

    private var selectedStyle = prefs.carBodyStyle
    private var selectedColor = prefs.carColorHex

    private val styleButtons = mutableListOf<Pair<CarBodyStyle, TextView>>()
    private val swatchViews = mutableListOf<Pair<Int, TextView>>()

    private val paintSwatches = listOf(
        "BLUE" to 0xFF3B82F6.toInt(),
        "SILVER" to 0xFF94A3B8.toInt(),
        "WHITE" to 0xFFE5E7EB.toInt(),
        "SLATE" to 0xFF475569.toInt(),
        "RED" to 0xFFC41E2A.toInt(),
        "GREEN" to 0xFF15803D.toInt(),
        "AMBER" to 0xFFD97706.toInt(),
        "SAND" to 0xFFB49B7A.toInt()
    )

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val title = TextView(context).apply {
            text = "VEHICLE GARAGE  //  CUSTOMIZE SILHOUETTE"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.08f
        }
        root.addView(title)

        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        // 1. Custom vehicle model name input
        content.addView(sectionLabel("YOUR VEHICLE MODEL NAME (E.G. VW GOLF, TOYOTA RAV4, MARUTI SWIFT)"))
        val modelEt = EditText(context).apply {
            hint = "Leave blank to use body style label"
            setText(prefs.customVehicleName)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = boxDrawable(palette.surface, palette.divider)
        }
        content.addView(modelEt, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))

        // 2. 3D Body Style selector
        content.addView(sectionLabel("3D BODY SILHOUETTE"))
        val styleRow1 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val styleRow2 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        CarBodyStyle.entries.forEachIndexed { idx, style ->
            val btn = makeBtn(style.label, 12f).apply {
                setOnClickListener {
                    selectedStyle = style
                    refreshSelections()
                }
            }
            styleButtons.add(style to btn)
            val lp = LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                if (idx % 3 != 2) rightMargin = dp(6)
            }
            if (idx < 3) styleRow1.addView(btn, lp) else styleRow2.addView(btn, lp)
        }
        content.addView(styleRow1, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
        content.addView(styleRow2, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // 3. Paint Swatches + Custom Hex
        content.addView(sectionLabel("PAINT COLOR SWATCHES OR CUSTOM HEX"))
        val hexEt = EditText(context).apply {
            hint = "#RRGGBB"
            setText(String.format(Locale.US, "#%06X", selectedColor and 0xFFFFFF))
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            fontFeatureSettings = ThemeTokens.TNUM_FEATURE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = boxDrawable(palette.surface, palette.divider)
        }

        val swatchRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        paintSwatches.forEachIndexed { idx, (name, color) ->
            val sw = TextView(context).apply {
                text = name
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
                setTextColor(if (color == 0xFFE5E7EB.toInt()) 0xFF111317.toInt() else 0xFFFFFFFF.toInt())
                setOnClickListener {
                    selectedColor = color
                    hexEt.setText(String.format(Locale.US, "#%06X", color and 0xFFFFFF))
                    refreshSelections()
                }
            }
            swatchViews.add(color to sw)
            swatchRow.addView(sw, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                if (idx < paintSwatches.lastIndex) rightMargin = dp(4)
            })
        }
        content.addView(swatchRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        content.addView(hexEt, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))

        // 4. Custom Photo / PNG silhouette import
        content.addView(sectionLabel("OR IMPORT YOUR OWN CAR PHOTO / PNG SILHOUETTE"))
        val photoRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val pickPhotoBtn = makeBtn("IMPORT PHOTO FROM GALLERY", 13f).apply {
            setOnClickListener {
                dismiss()
                onPickPhoto()
            }
        }
        photoRow.addView(pickPhotoBtn, LinearLayout.LayoutParams(0, dp(54), 1.6f).apply { rightMargin = dp(8) })
        if (prefs.carPhotoPath != null) {
            val clearPhotoBtn = makeBtn("USE 3D VECTOR", 13f).apply {
                setTextColor(palette.accentAmber)
                setOnClickListener {
                    prefs.carPhotoPath = null
                    onUpdated()
                    dismiss()
                }
            }
            photoRow.addView(clearPhotoBtn, LinearLayout.LayoutParams(0, dp(54), 1f))
        }
        content.addView(photoRow)

        val scroll = ScrollView(context).apply { addView(content) }
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })

        // Save / Cancel bottom bar
        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        val saveBtn = makeBtn("SAVE VEHICLE", 15f).apply {
            setTextColor(0xFFFFFFFF.toInt())
            background = boxDrawable(palette.accentAmber, palette.accentAmber)
            setOnClickListener {
                val rawHex = hexEt.text.toString().trim()
                val parsedColor = try {
                    Color.parseColor(rawHex)
                } catch (_: Exception) {
                    Toast.makeText(context, "Invalid hex color (use #RRGGBB)", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prefs.customVehicleName = modelEt.text.toString()
                prefs.carBodyStyle = selectedStyle
                prefs.carColorHex = parsedColor
                onUpdated()
                dismiss()
            }
        }
        val cancelBtn = makeBtn("CANCEL", 14f).apply {
            setOnClickListener { dismiss() }
        }
        bottomRow.addView(saveBtn, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1.5f).apply { rightMargin = dp(8) })
        bottomRow.addView(cancelBtn, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1f))
        root.addView(bottomRow)

        setContentView(root)
        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.78f).roundToInt(), (dm.heightPixels * 0.88f).roundToInt())
        refreshSelections()
    }

    private fun refreshSelections() {
        for ((style, btn) in styleButtons) {
            val active = style == selectedStyle
            btn.background = boxDrawable(if (active) palette.surfaceAlt else palette.surface, if (active) palette.accentAmber else palette.divider)
            btn.setTextColor(if (active) palette.accentAmber else palette.textPrimary)
        }
        for ((color, sw) in swatchViews) {
            val active = (color and 0xFFFFFF) == (selectedColor and 0xFFFFFF)
            sw.background = boxDrawable(color, if (active) 0xFFFFFFFF.toInt() else palette.divider, strokeDp = if (active) 3 else 1)
        }
    }

    private fun sectionLabel(text: String): TextView = TextView(context).apply {
        this.text = text
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
        setTextColor(palette.accentAmber)
        letterSpacing = 0.08f
        setPadding(0, dp(12), 0, dp(6))
    }

    private fun makeBtn(label: String, sizeDp: Float): TextView = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp)
        setTextColor(palette.textPrimary)
        background = boxDrawable(palette.surface, palette.divider)
    }

    private fun boxDrawable(fill: Int, stroke: Int, strokeDp: Int = 1) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(strokeDp), stroke)
        cornerRadius = dp(2).toFloat()
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
}
