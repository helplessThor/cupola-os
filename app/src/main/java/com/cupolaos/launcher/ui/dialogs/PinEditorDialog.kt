package com.cupolaos.launcher.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams
import android.view.Window
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.cupolaos.launcher.data.GeoPin
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dialog to save current GPS fix or enter coordinates manually for Home / Work quick-route pins.
 */
class PinEditorDialog(
    context: Context,
    themeMode: ThemeMode,
    label: String,
    existingPin: GeoPin?,
    currentGpsPin: GeoPin?,
    onSaved: (GeoPin?) -> Unit
) : Dialog(context) {

    private val density = context.resources.displayMetrics.density
    private val palette = ThemeTokens.paletteFor(themeMode)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val title = TextView(context).apply {
            text = "SET $label GPS PIN"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.08f
        }
        root.addView(title)

        val latEt = makeInput("Latitude (e.g. 12.9716)", existingPin?.lat?.let { String.format(Locale.US, "%.6f", it) })
        val lonEt = makeInput("Longitude (e.g. 77.5946)", existingPin?.lon?.let { String.format(Locale.US, "%.6f", it) })
        root.addView(latEt, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(12) })
        root.addView(lonEt, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(8) })

        if (currentGpsPin != null) {
            val useGpsBtn = makeBtn("USE CURRENT GPS FIX", palette.accentAmber).apply {
                setOnClickListener {
                    onSaved(currentGpsPin)
                    dismiss()
                }
            }
            root.addView(useGpsBtn, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(ThemeTokens.MIN_TOUCH_DP)).apply {
                topMargin = dp(12)
            })
        }

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        val saveBtn = makeBtn("SAVE PIN", palette.goodGreen).apply {
            setOnClickListener {
                val lat = latEt.text.toString().toDoubleOrNull()
                val lon = lonEt.text.toString().toDoubleOrNull()
                if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                    Toast.makeText(context, "Invalid latitude / longitude", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                onSaved(GeoPin(lat, lon))
                dismiss()
            }
        }
        val clearBtn = makeBtn("CLEAR", palette.alertRed).apply {
            setOnClickListener {
                onSaved(null)
                dismiss()
            }
        }
        btnRow.addView(saveBtn, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1.4f).apply { rightMargin = dp(8) })
        btnRow.addView(clearBtn, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1f))
        root.addView(btnRow)

        setContentView(root)
        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.52f).roundToInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun makeInput(hintText: String, initial: String?): EditText = EditText(context).apply {
        hint = hintText
        if (initial != null) setText(initial)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        setHintTextColor(palette.textMuted)
        setTextColor(palette.textPrimary)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = boxDrawable(palette.surface, palette.divider)
    }

    private fun makeBtn(label: String, strokeColor: Int): TextView = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        setTextColor(palette.textPrimary)
        background = boxDrawable(palette.surfaceAlt, strokeColor)
    }

    private fun boxDrawable(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(2).toFloat()
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
}
