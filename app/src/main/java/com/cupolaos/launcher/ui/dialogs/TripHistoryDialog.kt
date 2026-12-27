package com.cupolaos.launcher.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.cupolaos.launcher.data.GeoPin
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.data.TripRepository
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Displays auto-logged trip history, Last-Parked GPS pin with 1-tap navigation, and sprint reset.
 */
class TripHistoryDialog(
    context: Context,
    themeMode: ThemeMode,
    private val tripRepo: TripRepository,
    private val prefs: PrefsStore,
    private val onNavigateToParked: (GeoPin) -> Unit,
    private val onToggleSprintView: () -> Unit
) : Dialog(context) {

    private val density = context.resources.displayMetrics.density
    private val palette = ThemeTokens.paletteFor(themeMode)
    private val dateFmt = SimpleDateFormat("dd MMM HH:mm", Locale.US)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        val title = TextView(context).apply {
            text = "TRIPS & TELEMETRY"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(palette.textPrimary)
            letterSpacing = 0.08f
        }
        val sprintBtn = TextView(context).apply {
            text = "0-60 / 0-100 SPRINT"
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(palette.accentAmber)
            background = boxDrawable(palette.surface, palette.accentAmber)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener {
                onToggleSprintView()
                dismiss()
            }
        }
        headerRow.addView(title, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(sprintBtn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48)))
        root.addView(headerRow)

        // Last parked GPS pin card
        val parked = prefs.getParkedPin()
        val parkedRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = boxDrawable(palette.surface, palette.divider)
        }
        val parkedTv = TextView(context).apply {
            text = if (parked != null) {
                String.format(Locale.US, "LAST PARKED: %.5f, %.5f", parked.lat, parked.lon)
            } else {
                "LAST PARKED: NO GPS PIN RECORDED"
            }
            fontFeatureSettings = ThemeTokens.TNUM_FEATURE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(if (parked != null) palette.textPrimary else palette.textMuted)
        }
        parkedRow.addView(parkedTv, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        if (parked != null) {
            val navBtn = TextView(context).apply {
                text = "ROUTE"
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(palette.textPrimary)
                background = boxDrawable(palette.surfaceAlt, palette.accentAmber)
                setOnClickListener {
                    onNavigateToParked(parked)
                    dismiss()
                }
            }
            parkedRow.addView(navBtn, LinearLayout.LayoutParams(dp(92), dp(48)))
        }
        root.addView(parkedRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        // Trips list
        val listCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val trips = tripRepo.getRecentTrips()
        if (trips.isEmpty()) {
            val empty = TextView(context).apply {
                text = "NO COMPLETED TRIPS RECORDED YET"
                setTextColor(palette.textMuted)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(24), dp(12), dp(24))
            }
            listCol.addView(empty)
        } else {
            for (t in trips) {
                val mins = (t.durationSec / 60L).coerceAtLeast(1L)
                val tv = TextView(context).apply {
                    text = String.format(
                        Locale.US,
                        "%s   |   %.1f KM   |   %d MIN   |   AVG %.0f / MAX %.0f KM/H",
                        dateFmt.format(Date(t.startTimeMs)),
                        t.distanceKm,
                        mins,
                        t.avgSpeedKmh,
                        t.maxSpeedKmh
                    )
                    fontFeatureSettings = ThemeTokens.TNUM_FEATURE
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                    setTextColor(palette.textPrimary)
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    background = boxDrawable(palette.surface, palette.divider)
                }
                listCol.addView(tv, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                })
            }
        }
        val scroll = ScrollView(context).apply { addView(listCol) }
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.74f).roundToInt(), (dm.heightPixels * 0.80f).roundToInt())
    }

    private fun boxDrawable(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(2).toFloat()
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
}
