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
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.cupolaos.launcher.data.FuelEntry
import com.cupolaos.launcher.data.FuelRepository
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Built-in Fuel Log drawer/dialog for logging fill-ups and viewing recent SQLite fuel entries.
 */
class FuelLogDialog(
    context: Context,
    themeMode: ThemeMode,
    private val fuelRepo: FuelRepository,
    private val prefs: PrefsStore,
    private val onUpdated: () -> Unit
) : Dialog(context) {

    private val density = context.resources.displayMetrics.density
    private val palette = ThemeTokens.paletteFor(themeMode)
    private val historyContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val dateFmt = SimpleDateFormat("dd MMM yy", Locale.US)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val title = TextView(context).apply {
            text = "FUEL LOG & RANGE"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.08f
        }
        root.addView(title)

        // Form row 1: Odometer OR Trip Delta
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(8))
        }
        val odoEt = makeNumberInput("Odometer (km)")
        val tripEt = makeNumberInput("or Trip Delta (km)")
        row1.addView(odoEt, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(8) })
        row1.addView(tripEt, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(row1)

        // Form row 2: Amount Paid, Price/L, or Liters
        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        val amountEt = makeNumberInput("Amount (${prefs.currencyPrefix})")
        val priceEt = makeNumberInput("Price / L")
        val litersEt = makeNumberInput("or Liters")
        row2.addView(amountEt, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(8) })
        row2.addView(priceEt, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(8) })
        row2.addView(litersEt, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(row2)

        // Row 3: Full tank checkbox + ADD FILL-UP button
        val row3 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val fullCb = CheckBox(context).apply {
            text = "FULL TANK"
            isChecked = true
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        }
        val addBtn = TextView(context).apply {
            text = "LOG FILL-UP"
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setTextColor(0xFFFFFFFF.toInt())
            background = boxDrawable(palette.accentAmber, palette.accentAmber)
            setOnClickListener {
                val amount = amountEt.text.toString().toDoubleOrNull()
                val price = priceEt.text.toString().toDoubleOrNull()
                val liters = litersEt.text.toString().toDoubleOrNull()
                val odo = odoEt.text.toString().toDoubleOrNull()
                val trip = tripEt.text.toString().toDoubleOrNull()

                if (amount == null || amount <= 0.0 || (price == null && liters == null)) {
                    Toast.makeText(context, "Enter amount and either price/L or liters", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                fuelRepo.addEntry(
                    FuelEntry(
                        timestampMs = System.currentTimeMillis(),
                        odometerKm = odo,
                        tripDeltaKm = trip,
                        amountPaid = amount,
                        pricePerLiter = price,
                        liters = liters,
                        isFullTank = fullCb.isChecked
                    )
                )
                amountEt.setText("")
                tripEt.setText("")
                litersEt.setText("")
                renderHistory()
                onUpdated()
            }
        }
        row3.addView(fullCb, LinearLayout.LayoutParams(0, dp(52), 1f))
        row3.addView(addBtn, LinearLayout.LayoutParams(dp(180), dp(ThemeTokens.MIN_TOUCH_DP)))
        root.addView(row3)

        val scroll = ScrollView(context).apply { addView(historyContainer) }
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.74f).roundToInt(), (dm.heightPixels * 0.84f).roundToInt())
        renderHistory()
    }

    private fun renderHistory() {
        historyContainer.removeAllViews()
        val entries = fuelRepo.getAllEntries()
        if (entries.isEmpty()) {
            val empty = TextView(context).apply {
                text = "NO FUEL ENTRIES LOGGED YET"
                setTextColor(palette.textMuted)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(24), dp(12), dp(24))
            }
            historyContainer.addView(empty)
            return
        }
        for (e in entries) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = boxDrawable(palette.surface, palette.divider)
            }
            val litStr = e.resolvedLiters()?.let { String.format(Locale.US, "%.1fL", it) } ?: "--L"
            val distStr = when {
                e.odometerKm != null -> String.format(Locale.US, "ODO %.0f", e.odometerKm)
                e.tripDeltaKm != null -> String.format(Locale.US, "+%.0f KM", e.tripDeltaKm)
                else -> "--"
            }
            val info = TextView(context).apply {
                text = String.format(
                    Locale.US,
                    "%s  |  %s %.0f  |  %s  |  %s%s",
                    dateFmt.format(Date(e.timestampMs)),
                    prefs.currencyPrefix,
                    e.amountPaid,
                    litStr,
                    distStr,
                    if (e.isFullTank) " [FULL]" else ""
                )
                fontFeatureSettings = ThemeTokens.TNUM_FEATURE
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                setTextColor(palette.textPrimary)
            }
            val del = TextView(context).apply {
                text = "DEL"
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                setTextColor(palette.alertRed)
                background = boxDrawable(palette.bg, palette.divider)
                setOnClickListener {
                    fuelRepo.deleteEntry(e.id)
                    renderHistory()
                    onUpdated()
                }
            }
            row.addView(info, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(del, LinearLayout.LayoutParams(dp(64), dp(44)))
            historyContainer.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })
        }
    }

    private fun makeNumberInput(hintText: String): EditText = EditText(context).apply {
        hint = hintText
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setHintTextColor(palette.textMuted)
        setTextColor(palette.textPrimary)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = boxDrawable(palette.surface, palette.divider)
    }

    private fun boxDrawable(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(2).toFloat()
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
}
