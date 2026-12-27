package com.cupolaos.launcher.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import com.cupolaos.launcher.data.FuelAlertLevel
import com.cupolaos.launcher.data.UnitFormatter
import com.cupolaos.launcher.theme.ThemePalette
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.DashboardState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Custom Canvas Fuel Range Bar displaying live GPS-decremented DTE, rolling km/L, and monthly spend.
 * Amber alert < 60 km, Red alert < 30 km, honest empty state when zero fuel entries exist.
 */
class FuelRangeBarView(context: Context) : View(context) {
    private var state: DashboardState = DashboardState()
    private var palette: ThemePalette = ThemeTokens.NIGHT
    private val density = context.resources.displayMetrics.density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        letterSpacing = 0.08f
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
    }

    fun updateState(newState: DashboardState) {
        state = newState
        palette = ThemeTokens.paletteFor(newState.themeMode)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padX = 16f * density
        val padY = 10f * density

        bgPaint.color = palette.surface
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val accentColor = when (state.fuelAlertLevel) {
            FuelAlertLevel.RED -> palette.alertRed
            FuelAlertLevel.AMBER -> palette.accentAmber
            FuelAlertLevel.NORMAL -> palette.goodGreen
            FuelAlertLevel.NONE -> palette.textMuted
        }

        // Top row: DTE (left), AVG (center), MONTH (right)
        labelPaint.textSize = 11f * density
        labelPaint.color = palette.textMuted
        valuePaint.textSize = (18f * density).coerceAtMost(h * 0.28f)

        val labelY = padY + labelPaint.textSize
        val valueY = labelY + valuePaint.textSize + 4f * density

        val u = state.unitSystem
        val dUnit = UnitFormatter.distUnit(u)
        val eUnit = UnitFormatter.fuelEconomyUnit(u)

        // Left: DTE
        labelPaint.textAlign = Paint.Align.LEFT
        valuePaint.textAlign = Paint.Align.LEFT
        canvas.drawText("DTE", padX, labelY, labelPaint)
        valuePaint.color = if (state.fuelAlertLevel == FuelAlertLevel.RED || state.fuelAlertLevel == FuelAlertLevel.AMBER) {
            accentColor
        } else {
            palette.textPrimary
        }
        val dteText = state.fuelDteKm?.let { "${UnitFormatter.kmToDisplay(it, u).roundToInt()} $dUnit" } ?: "-- $dUnit"
        canvas.drawText(dteText, padX, valueY, valuePaint)

        // Center: AVG km/L or MPG
        labelPaint.textAlign = Paint.Align.CENTER
        valuePaint.textAlign = Paint.Align.CENTER
        canvas.drawText("AVG", w * 0.5f, labelY, labelPaint)
        valuePaint.color = palette.textPrimary
        val avgText = state.fuelRollingKmPerL?.let {
            String.format(Locale.US, "%.1f %s", UnitFormatter.kmPerLToDisplay(it, u), eUnit)
        } ?: "-- $eUnit"
        canvas.drawText(avgText, w * 0.5f, valueY, valuePaint)

        // Right: MONTH spend or TAP TO LOG
        labelPaint.textAlign = Paint.Align.RIGHT
        valuePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("MONTH", w - padX, labelY, labelPaint)
        val monthly = state.fuelMonthlySpend
        val monthText = if (monthly != null && monthly > 0.0) {
            valuePaint.color = palette.textPrimary
            String.format(Locale.US, "%s %.0f", state.fuelCurrency, monthly)
        } else {
            valuePaint.color = palette.textMuted
            "NO FUEL LOG"
        }
        canvas.drawText(monthText, w - padX, valueY, valuePaint)

        // Bottom precision horizontal gauge bar
        val barH = 10f * density
        val barTop = (h - padY - barH).coerceAtLeast(valueY + 8f * density)
        val barLeft = padX
        val barRight = w - padX
        val barW = (barRight - barLeft).coerceAtLeast(10f)

        trackPaint.color = palette.bg
        canvas.drawRect(barLeft, barTop, barRight, barTop + barH, trackPaint)

        val dte = state.fuelDteKm
        val kpl = state.fuelRollingKmPerL
        val maxRangeKm = if (kpl != null && kpl > 0.0) state.fuelTankCapacityLiters * kpl else 500.0
        val fraction = if (dte != null && maxRangeKm > 0.0) {
            (dte / maxRangeKm).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        if (fraction > 0f) {
            fillPaint.color = accentColor
            canvas.drawRect(barLeft, barTop, barLeft + barW * fraction, barTop + barH, fillPaint)
        }

        borderPaint.color = palette.divider
        borderPaint.strokeWidth = 1f * density
        canvas.drawRect(barLeft, barTop, barRight, barTop + barH, borderPaint)
    }
}
