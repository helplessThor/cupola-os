package com.cupolaos.launcher.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import com.cupolaos.launcher.data.UnitFormatter
import com.cupolaos.launcher.data.UnitSystem
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemePalette
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.DashboardState
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Custom Canvas Speedometer / Stationary Clock+Trip / Sprint Overlay / Optional OBD-II strip.
 * Zero allocations inside onDraw(), strict tabular numerals ("tnum"), crisp bulkhead geometry.
 */
class SpeedometerView(context: Context) : View(context) {
    private var state: DashboardState = DashboardState()
    private var palette: ThemePalette = ThemeTokens.NIGHT
    private val density = context.resources.displayMetrics.density

    // Pre-allocated paints & paths (zero allocations in onDraw)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val primaryNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        textAlign = Paint.Align.CENTER
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.14f
    }
    private val microLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        textAlign = Paint.Align.LEFT
        letterSpacing = 0.06f
    }
    private val microRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        textAlign = Paint.Align.RIGHT
        letterSpacing = 0.06f
    }
    private val microCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.08f
    }

    private val octagonPath = Path()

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
        val isEclipse = state.themeMode == ThemeMode.ECLIPSE

        bgPaint.color = palette.bg
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Top telemetry strip (skipped in Eclipse for pure stealth minimal view)
        val topBarH = if (isEclipse) 0f else 28f * density
        if (!isEclipse) {
            microLeftPaint.color = palette.textMuted
            microLeftPaint.textSize = (12.5f * density).coerceAtMost(h * 0.065f)
            microRightPaint.color = palette.textMuted
            microRightPaint.textSize = microLeftPaint.textSize

            val hdgText = state.headingDeg?.let {
                String.format(Locale.US, "HDG %03d° %s", it.roundToInt() % 360, cardinal(it))
            } ?: "HDG --"
            val u = state.unitSystem
            val altUnit = UnitFormatter.altUnit(u)
            val altIncText = when {
                state.inclinePct != null && state.altitudeM != null ->
                    String.format(Locale.US, "%+.1f%%  %d%s", state.inclinePct, UnitFormatter.metersToAltDisplay(state.altitudeM!!, u), altUnit)
                state.altitudeM != null ->
                    String.format(Locale.US, "%d%s", UnitFormatter.metersToAltDisplay(state.altitudeM!!, u), altUnit)
                else -> "ALT --"
            }
            val topBaseline = padY + microLeftPaint.textSize
            canvas.drawText("$hdgText   $altIncText", padX, topBaseline, microLeftPaint)

            val tripStr = String.format(
                Locale.US,
                "TRIP %.1f %s  %s",
                UnitFormatter.kmToDisplay(state.tripDistanceKm, u),
                UnitFormatter.distUnit(u),
                formatDuration(state.tripDurationSec)
            )
            canvas.drawText(tripStr, w - padX, topBaseline, microRightPaint)

            dividerPaint.color = palette.divider
            dividerPaint.strokeWidth = 1f * density
            canvas.drawLine(padX, topBarH + 4f * density, w - padX, topBarH + 4f * density, dividerPaint)
        }

        // Optional OBD-II bottom micro-strip (ONLY when enabled & not Eclipse)
        val obdBarH = if (state.obdEnabled && !isEclipse) 28f * density else 0f
        if (state.obdEnabled && !isEclipse) {
            val obdTop = h - obdBarH
            dividerPaint.color = palette.divider
            dividerPaint.strokeWidth = 1f * density
            canvas.drawLine(padX, obdTop, w - padX, obdTop, dividerPaint)

            microCenterPaint.textSize = 12f * density
            microCenterPaint.color = if (state.obdConnected) palette.accentAmber else palette.textMuted
            val vStr = state.obdVoltageV?.let { String.format(Locale.US, "%.1fV", it) } ?: "--V"
            val cStr = state.obdCoolantTempC?.let { "${it}°C" } ?: "--°C"
            val rpmStr = state.obdRpm?.let { "$it RPM" } ?: "-- RPM"
            val dtcStr = if (state.obdDtcCount > 0) "${state.obdDtcCount} DTC" else "0 DTC"
            val obdText = "OBD  $vStr   |   CLT $cStr   |   $rpmStr   |   $dtcStr"
            canvas.drawText(obdText, w * 0.5f, obdTop + obdBarH * 0.68f, microCenterPaint)
        }

        // Center focal region
        val contentTop = if (isEclipse) padY else topBarH + 8f * density
        val contentBottom = h - obdBarH - padY
        val contentH = (contentBottom - contentTop).coerceAtLeast(40f)
        val cx = w * 0.5f
        val cy = contentTop + contentH * 0.5f

        // Crisp octagonal precision bulkhead ring (illuminates red on overspeed)
        val ringRadius = min(w * 0.42f, contentH * 0.44f)
        buildOctagonPath(octagonPath, cx, cy, ringRadius)
        ringPaint.strokeWidth = if (state.isOverspeed) 3.5f * density else 1.5f * density
        ringPaint.color = when {
            state.isOverspeed -> palette.alertRed
            isEclipse -> palette.divider
            else -> palette.divider
        }
        canvas.drawPath(octagonPath, ringPaint)

        // Sprint overlay mode (tapped inside center deck)
        if (state.sprintOverlayVisible && !isEclipse) {
            drawSprintOverlay(canvas, cx, cy, contentH)
            return
        }

        val showClockPrimary = !isEclipse &&
            state.autoClockSwapEnabled &&
            state.hasGpsFix &&
            (state.speedKmh ?: 0f) < 0.5f &&
            state.stationarySeconds >= 15L

        val u = state.unitSystem
        val speedUnitLabel = UnitFormatter.speedUnit(u)

        if (showClockPrimary) {
            // Stationary >15s: Clock + Date + 0 KM/H or 0 MPH badge
            val clockSize = (contentH * 0.36f).coerceIn(40f * density, 96f * density)
            primaryNumPaint.textSize = clockSize
            primaryNumPaint.color = palette.textPrimary
            val baseline = cy + clockSize * 0.16f
            canvas.drawText(state.clockText, cx, baseline, primaryNumPaint)

            unitPaint.textSize = (clockSize * 0.19f).coerceAtLeast(12f * density)
            unitPaint.color = palette.textMuted
            canvas.drawText("${state.dateText}   |   0 $speedUnitLabel", cx, baseline + unitPaint.textSize * 1.9f, unitPaint)
        } else {
            // Primary Speedometer readout
            val speedVal = state.speedKmh
            val speedText = if (state.hasGpsFix && speedVal != null) {
                UnitFormatter.kmhToDisplay(speedVal, u).roundToInt().toString()
            } else {
                "--"
            }

            val maxNumSize = if (isEclipse) 144f * density else 120f * density
            val numSize = (contentH * 0.46f).coerceIn(44f * density, maxNumSize)
            primaryNumPaint.textSize = numSize
            primaryNumPaint.color = when {
                state.isOverspeed -> palette.alertRed
                else -> palette.textPrimary
            }

            val numBaseline = cy + numSize * 0.24f
            canvas.drawText(speedText, cx, numBaseline, primaryNumPaint)

            // Unit / status sub-label
            val subText = if (state.hasGpsFix) speedUnitLabel else "NO GPS"
            unitPaint.textSize = (numSize * 0.18f).coerceIn(13f * density, 22f * density)
            unitPaint.color = when {
                !state.hasGpsFix -> palette.accentAmber
                state.isOverspeed -> palette.alertRed
                else -> palette.textMuted
            }
            canvas.drawText(subText, cx, numBaseline + unitPaint.textSize * 1.45f, unitPaint)

            // Overspeed alert pill cleanly inside top of ring or compact live clock inside top of ring
            if (state.isOverspeed) {
                val limitDisp = UnitFormatter.kmhToDisplay(state.overspeedLimitKmh.toFloat(), u).roundToInt()
                val badgeText = "OVERSPEED  $limitDisp"
                microCenterPaint.textSize = (12f * density).coerceAtLeast(10.5f * density)
                val tw = microCenterPaint.measureText(badgeText)
                val bw = tw + 18f * density
                val bh = 20f * density
                val bx = cx - bw * 0.5f
                val by = cy - ringRadius * 0.78f
                badgeFillPaint.color = palette.alertRed
                canvas.drawRect(bx, by, bx + bw, by + bh, badgeFillPaint)
                microCenterPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawText(badgeText, cx, by + bh * 0.72f, microCenterPaint)
            } else if (!isEclipse) {
                microCenterPaint.textSize = (13.5f * density).coerceAtMost(contentH * 0.10f)
                microCenterPaint.color = palette.textMuted
                canvas.drawText(state.clockText, cx, cy - ringRadius * 0.62f, microCenterPaint)
            }
        }
    }

    private fun drawSprintOverlay(canvas: Canvas, cx: Float, cy: Float, contentH: Float) {
        microCenterPaint.textSize = 13f * density
        microCenterPaint.color = palette.accentAmber
        val status = if (state.sprintArmed) "SPRINT TIMER  [ARMED]" else "SPRINT TIMER  [STOP 2S TO ARM]"
        canvas.drawText(status, cx, cy - contentH * 0.28f, microCenterPaint)

        primaryNumPaint.textSize = (contentH * 0.22f).coerceIn(22f * density, 44f * density)
        primaryNumPaint.color = palette.textPrimary
        val isImp = state.unitSystem == UnitSystem.IMPERIAL
        val s60 = state.sprint0to60Sec?.let { String.format(Locale.US, if (isImp) "0-37:  %.1fs" else "0-60:  %.1fs", it) }
            ?: if (isImp) "0-37:  --.-s" else "0-60:  --.-s"
        val s100 = state.sprint0to100Sec?.let { String.format(Locale.US, if (isImp) "0-60:  %.1fs" else "0-100: %.1fs", it) }
            ?: if (isImp) "0-60:  --.-s" else "0-100: --.-s"
        canvas.drawText(s60, cx, cy - 4f * density, primaryNumPaint)
        canvas.drawText(s100, cx, cy + primaryNumPaint.textSize * 1.25f, primaryNumPaint)

        unitPaint.textSize = 11.5f * density
        unitPaint.color = palette.textMuted
        canvas.drawText("TAP TO RETURN TO SPEED", cx, cy + contentH * 0.36f, unitPaint)
    }

    private fun buildOctagonPath(path: Path, cx: Float, cy: Float, r: Float) {
        path.reset()
        val cut = r * 0.4142f
        path.moveTo(cx - cut, cy - r)
        path.lineTo(cx + cut, cy - r)
        path.lineTo(cx + r, cy - cut)
        path.lineTo(cx + r, cy + cut)
        path.lineTo(cx + cut, cy + r)
        path.lineTo(cx - cut, cy + r)
        path.lineTo(cx - r, cy + cut)
        path.lineTo(cx - r, cy - cut)
        path.close()
    }

    private fun cardinal(deg: Float): String {
        val norm = ((deg % 360f) + 360f) % 360f
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return dirs[((norm + 22.5f) / 45f).toInt() % 8]
    }

    private fun formatDuration(sec: Long): String {
        val s = sec.coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02dH", h, m)
        else String.format(Locale.US, "%02d:%02d", m, s % 60L)
    }
}
