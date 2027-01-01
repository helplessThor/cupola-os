package com.cupolaos.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import com.cupolaos.launcher.R
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.data.UnitFormatter
import com.cupolaos.launcher.telemetry.HealthKind
import com.cupolaos.launcher.telemetry.HealthSeverity
import com.cupolaos.launcher.telemetry.VehicleDynamics
import com.cupolaos.launcher.telemetry.VehicleHealthAlert
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemePalette
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.DashboardState
import java.util.Locale

private data class CarAnchors(
    val headNearX: Float,
    val headNearY: Float,
    val headFarX: Float,
    val headFarY: Float,
    val tailX: Float,
    val tailY: Float,
    val hoodX: Float,
    val hoodY: Float
)

/**
 * Photorealistic 3D studio vehicle renderer backed by compact alpha-transparent WebP assets
 * (~0.6 MB RAM for active model, zero allocations inside onDraw, zero GPU blur filters).
 * Features dynamic telemetry-driven cockpit effects:
 *  - Night auto-headlight beams + illuminated lamp lenses (off in Day mode)
 *  - Live GPS-deceleration red brake-light flare + rear floor wash + BRAKE status tag
 *  - Speed-synced scrolling road ticks & subtle motion streaks (0% CPU when parked/paused)
 *  - OBD-II engine-bay diagnostic leader-line callout for overheat, battery, or DTC faults
 */
class CarSilhouetteView(context: Context) : View(context) {
    private var state: DashboardState = DashboardState()
    private var palette: ThemePalette = ThemeTokens.NIGHT
    private val density = context.resources.displayMetrics.density

    private var loadedStyle: CarBodyStyle? = null
    private var cachedCarBitmap: Bitmap? = null

    private var animationsActive = true
    private var motionRunning = false
    private var roadPhase = 0f
    private var lastFrameUptimeMs = 0L

    // Pre-allocated Paints, Paths & Rects (zero allocations inside onDraw)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val effectFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val calloutBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        letterSpacing = 0.10f
    }
    private val calloutTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        letterSpacing = 0.06f
        textAlign = Paint.Align.LEFT
    }

    private val srcRect = Rect()
    private val dstRect = RectF()
    private val shadowRect = RectF()
    private val glowRect = RectF()
    private val badgeRect = RectF()
    private val beamPath = Path()

    // Cached beam shaders (rebuilt only when geometry or intensity changes — zero per-frame alloc)
    private var cachedHeadKey = 0L
    private var cachedHeadOuterShader: LinearGradient? = null
    private var cachedHeadInnerShader: LinearGradient? = null
    private var cachedBrakeKey = 0L
    private var cachedBrakeShader: LinearGradient? = null

    private val motionRunnable = object : Runnable {
        override fun run() {
            if (!shouldAnimateRoad()) {
                motionRunning = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dtSec = if (lastFrameUptimeMs > 0L) {
                ((now - lastFrameUptimeMs) / 1000f).coerceIn(0.001f, 0.1f)
            } else {
                0.016f
            }
            lastFrameUptimeMs = now
            roadPhase = VehicleDynamics.advanceRoadPhase(roadPhase, state.speedKmh ?: 0f, dtSec)
            invalidate()
            postOnAnimation(this)
        }
    }

    fun updateState(newState: DashboardState) {
        state = newState
        palette = ThemeTokens.paletteFor(newState.themeMode)
        ensureCarBitmapLoaded(newState.carStyle)
        updatePaintTintFilter(newState.carStyle, newState.carColorHex)
        syncMotionLoop()
        invalidate()
    }

    fun setAnimationsActive(active: Boolean) {
        animationsActive = active
        syncMotionLoop()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncMotionLoop()
    }

    override fun onDetachedFromWindow() {
        stopMotionLoop()
        super.onDetachedFromWindow()
        recycleCachedCar()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncMotionLoop()
    }

    private fun shouldAnimateRoad(): Boolean {
        val speed = state.speedKmh ?: 0f
        return animationsActive &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            state.themeMode != ThemeMode.ECLIPSE &&
            state.carPhotoBitmap == null &&
            speed >= 3f
    }

    private fun syncMotionLoop() {
        if (shouldAnimateRoad()) {
            if (!motionRunning) {
                motionRunning = true
                lastFrameUptimeMs = SystemClock.uptimeMillis()
                postOnAnimation(motionRunnable)
            }
        } else {
            stopMotionLoop()
        }
    }

    private fun stopMotionLoop() {
        if (motionRunning) {
            motionRunning = false
            removeCallbacks(motionRunnable)
        }
    }

    private fun ensureCarBitmapLoaded(style: CarBodyStyle) {
        if (loadedStyle == style && cachedCarBitmap != null && !cachedCarBitmap!!.isRecycled) return
        recycleCachedCar()
        val resId = when (style) {
            CarBodyStyle.EON_MAGNA -> R.drawable.car_eon_magna
            CarBodyStyle.HATCH_3D -> R.drawable.car_hatch_3d
            CarBodyStyle.SEDAN_3D -> R.drawable.car_sedan_3d
            CarBodyStyle.SUV_3D -> R.drawable.car_suv_3d
            CarBodyStyle.TRUCK_3D -> R.drawable.car_truck_3d
        }
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        cachedCarBitmap = try {
            BitmapFactory.decodeResource(resources, resId, opts)
        } catch (_: Exception) {
            null
        }
        loadedStyle = style
    }

    private fun recycleCachedCar() {
        cachedCarBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        cachedCarBitmap = null
        loadedStyle = null
    }

    private fun updatePaintTintFilter(style: CarBodyStyle, colorHex: Int) {
        val rgb = colorHex and 0xFFFFFF
        val isNaturalDefault = when (style) {
            CarBodyStyle.EON_MAGNA -> rgb == 0xC41E2A
            else -> rgb == 0x94A3B8 || rgb == 0xE5E7EB || rgb == 0x475569
        }
        if (isNaturalDefault) {
            bitmapPaint.colorFilter = null
            return
        }

        val tr = Color.red(colorHex) / 255f
        val tg = Color.green(colorHex) / 255f
        val tb = Color.blue(colorHex) / 255f
        val mix = 0.34f
        val keep = 1f - mix
        val cm = ColorMatrix(
            floatArrayOf(
                keep + mix * (0.45f + tr * 0.95f), 0f, 0f, 0f, (tr - 0.5f) * 28f,
                0f, keep + mix * (0.45f + tg * 0.95f), 0f, 0f, (tg - 0.5f) * 28f,
                0f, 0f, keep + mix * (0.45f + tb * 0.95f), 0f, (tb - 0.5f) * 28f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        bitmapPaint.colorFilter = ColorMatrixColorFilter(cm)
    }

    private fun anchorsFor(style: CarBodyStyle): CarAnchors = when (style) {
        CarBodyStyle.EON_MAGNA -> CarAnchors(0.67f, 0.47f, 0.94f, 0.43f, 0.055f, 0.25f, 0.79f, 0.31f)
        CarBodyStyle.HATCH_3D -> CarAnchors(0.69f, 0.54f, 0.96f, 0.50f, 0.025f, 0.33f, 0.78f, 0.37f)
        CarBodyStyle.SEDAN_3D -> CarAnchors(0.74f, 0.52f, 0.97f, 0.48f, 0.022f, 0.31f, 0.79f, 0.34f)
        CarBodyStyle.SUV_3D -> CarAnchors(0.70f, 0.47f, 0.97f, 0.44f, 0.030f, 0.34f, 0.80f, 0.30f)
        CarBodyStyle.TRUCK_3D -> CarAnchors(0.80f, 0.50f, 0.98f, 0.46f, 0.018f, 0.27f, 0.82f, 0.33f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgPaint.color = palette.surface
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Custom user gallery vehicle photo
        val photo = state.carPhotoBitmap
        if (photo != null && !photo.isRecycled) {
            val pad = 8f * density
            dstRect.set(pad, pad, w - pad, h - pad - 14f * density)
            srcRect.set(0, 0, photo.width, photo.height)
            bitmapPaint.colorFilter = null
            canvas.drawBitmap(photo, srcRect, dstRect, bitmapPaint)
            linePaint.color = palette.divider
            linePaint.strokeWidth = 1f * density
            canvas.drawRect(dstRect, linePaint)
            drawModelTag(canvas, 20f * density, h - 4f * density)
            return
        }

        val floorY = h * 0.85f
        val marginX = 20f * density
        val speedKmh = state.speedKmh ?: 0f

        drawRoadBaseline(canvas, w, floorY, marginX, speedKmh)

        val bmp = cachedCarBitmap
        if (bmp != null && !bmp.isRecycled) {
            val availW = (w - marginX * 2f).coerceAtLeast(40f)
            val availH = (floorY - 6f * density).coerceAtLeast(40f)
            val aspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)

            var drawW = (availW * 0.86f).coerceAtMost(availH * aspect)
            var drawH = drawW / aspect
            if (drawH > availH) {
                drawH = availH
                drawW = drawH * aspect
            }

            val left = (w - drawW) * 0.5f
            val bottom = floorY + 2f * density
            val top = (bottom - drawH).coerceAtLeast(4f * density)
            dstRect.set(left, top, left + drawW, top + drawH)

            val anchors = anchorsFor(state.carStyle)

            // 1. Grounded flat studio contact shadow under tires
            shadowRect.set(
                left + drawW * 0.08f,
                floorY - drawH * 0.11f,
                left + drawW * 0.92f,
                floorY + drawH * 0.06f
            )
            shadowPaint.color = if (state.themeMode == ThemeMode.DAY) 0x24000000 else 0x8A000000.toInt()
            canvas.drawOval(shadowRect, shadowPaint)

            // 2. Night headlight beam cones (drawn behind car so beams project cleanly out ahead)
            val showHeadlights = state.themeMode == ThemeMode.NIGHT
            val beamStrength = if (speedKmh >= 3f) 1.0f else 0.65f
            if (showHeadlights) {
                drawHeadlightBeams(canvas, w, floorY, anchors, beamStrength)
            }

            // 3. Rear brake wash & floor reflection (drawn behind rear corner)
            val braking = state.isBraking
            val brakeIntensity = state.brakingIntensity.coerceIn(0.45f, 1.0f)
            if (braking) {
                drawBrakeWashBehind(canvas, floorY, anchors, brakeIntensity)
            }

            // 4. Photorealistic 3D studio vehicle bitmap
            srcRect.set(0, 0, bmp.width, bmp.height)
            canvas.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)

            // 5. Crisp front headlamp lens glints on top of housings
            if (showHeadlights) {
                drawHeadlightLenses(canvas, anchors, beamStrength)
            }

            // 6. Crisp red LED brake core on top of rear taillight edge
            if (braking) {
                drawBrakeCore(canvas, anchors, brakeIntensity)
            }

            // 7. OBD-II engine-bay health callout (invisible when healthy or OBD off)
            val healthAlert = VehicleDynamics.evaluateHealth(
                obdEnabled = state.obdEnabled,
                obdConnected = state.obdConnected,
                voltageV = state.obdVoltageV,
                coolantTempC = state.obdCoolantTempC,
                dtcCount = state.obdDtcCount
            )
            if (healthAlert != null) {
                drawObdHealthCallout(canvas, w, marginX, floorY, anchors, healthAlert)
            }
        }

        drawModelTag(canvas, marginX, h - 5f * density)
        if (state.isBraking) {
            drawBrakeTag(canvas, w - marginX, h - 5f * density)
        }
    }

    private fun drawRoadBaseline(canvas: Canvas, w: Float, floorY: Float, marginX: Float, speedKmh: Float) {
        val rightX = w - marginX
        val span = (rightX - marginX).coerceAtLeast(1f)
        linePaint.color = palette.divider
        linePaint.strokeWidth = 1f * density
        canvas.drawLine(marginX, floorY, rightX, floorY, linePaint)

        val tickCount = 12
        val tickStep = span / tickCount
        val offsetPx = if (speedKmh >= 3f) roadPhase * tickStep else 0f
        for (i in 0..tickCount) {
            val tx = marginX + i * tickStep - offsetPx
            if (tx < marginX - 0.5f || tx > rightX + 0.5f) continue
            val th = if (i % 3 == 0) 5f * density else 2.5f * density
            canvas.drawLine(tx, floorY, tx, floorY + th, linePaint)
        }

        // Subtle speed-synced horizontal road streaks when cruising >= 10 km/h
        if (speedKmh >= 10f) {
            val speedNorm = ((speedKmh - 10f) / 100f).coerceIn(0.25f, 1f)
            val streakAlpha = (36f + speedNorm * 44f).toInt().coerceIn(30, 88)
            linePaint.color = withAlpha(palette.textMuted, streakAlpha)
            linePaint.strokeWidth = 1.2f * density
            val dashLen = (14f + speedNorm * 22f) * density
            val streakY = floorY + 3.2f * density
            for (k in 0 until 3) {
                val frac = ((k * 0.34f - roadPhase * 0.34f) % 1f + 1f) % 1f
                val sx = marginX + frac * (span - dashLen)
                canvas.drawLine(sx, streakY, sx + dashLen, streakY, linePaint)
            }
        }
    }

    private fun drawHeadlightBeams(
        canvas: Canvas,
        w: Float,
        floorY: Float,
        anchors: CarAnchors,
        strength: Float
    ) {
        val nearX = dstRect.left + dstRect.width() * anchors.headNearX
        val nearY = dstRect.top + dstRect.height() * anchors.headNearY
        val farX = dstRect.left + dstRect.width() * anchors.headFarX
        val farY = dstRect.top + dstRect.height() * anchors.headFarY
        val reach = (dstRect.width() * 0.44f).coerceAtLeast(56f * density)
        val endX = (farX + reach).coerceAtMost(w - 2f * density)
        val nearEndX = (nearX + reach * 0.96f).coerceAtMost(w - 2f * density)

        val headKey = (nearX.toInt().toLong() shl 40) xor
            (endX.toInt().toLong() shl 20) xor
            ((strength * 100f).toInt().toLong())
        if (headKey != cachedHeadKey || cachedHeadOuterShader == null || cachedHeadInnerShader == null) {
            cachedHeadKey = headKey
            cachedHeadOuterShader = LinearGradient(
                nearX, nearY, endX, floorY,
                intArrayOf(
                    withAlpha(0xFFF8E0, (46f * strength).toInt()),
                    withAlpha(0xFFF6DC, (20f * strength).toInt()),
                    withAlpha(0xFFF6DC, 0)
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            cachedHeadInnerShader = LinearGradient(
                nearX, nearY, nearEndX, floorY,
                intArrayOf(
                    withAlpha(0xFFFDF2, (64f * strength).toInt()),
                    withAlpha(0xFFFBEB, (26f * strength).toInt()),
                    withAlpha(0xFFFBEB, 0)
                ),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        // Outer soft warm-white volumetric beam cone (fades smoothly to 0% alpha)
        effectFillPaint.color = 0xFFFFFFFF.toInt()
        effectFillPaint.shader = cachedHeadOuterShader
        beamPath.reset()
        beamPath.moveTo(nearX, nearY - 3f * density)
        beamPath.lineTo(endX, (farY - dstRect.height() * 0.08f).coerceAtLeast(6f * density))
        beamPath.lineTo(endX, floorY + 2f * density)
        beamPath.lineTo(nearX + dstRect.width() * 0.06f, floorY)
        beamPath.close()
        canvas.drawPath(beamPath, effectFillPaint)

        // Inner brighter beam core from near headlight
        effectFillPaint.shader = cachedHeadInnerShader
        beamPath.reset()
        beamPath.moveTo(nearX, nearY - 1.5f * density)
        beamPath.lineTo(nearEndX, farY + dstRect.height() * 0.03f)
        beamPath.lineTo(nearEndX, (floorY - 1f * density).coerceAtLeast(nearY + 8f * density))
        beamPath.lineTo(nearX + dstRect.width() * 0.04f, nearY + 6f * density)
        beamPath.close()
        canvas.drawPath(beamPath, effectFillPaint)

        // Subtle illuminated road reflection ahead of front bumper (uses same fade shader)
        glowRect.set(
            dstRect.right - dstRect.width() * 0.10f,
            floorY - 4f * density,
            endX,
            floorY + 3f * density
        )
        canvas.drawOval(glowRect, effectFillPaint)
        effectFillPaint.shader = null
    }

    private fun drawHeadlightLenses(canvas: Canvas, anchors: CarAnchors, strength: Float) {
        val nearX = dstRect.left + dstRect.width() * anchors.headNearX
        val nearY = dstRect.top + dstRect.height() * anchors.headNearY
        val farX = dstRect.left + dstRect.width() * anchors.headFarX
        val farY = dstRect.top + dstRect.height() * anchors.headFarY

        // Soft lens halo
        effectFillPaint.color = withAlpha(0xFFE8A3, (64f * strength).toInt())
        glowRect.set(nearX - 7f * density, nearY - 4f * density, nearX + 7f * density, nearY + 4f * density)
        canvas.drawOval(glowRect, effectFillPaint)
        glowRect.set(farX - 5f * density, farY - 3.2f * density, farX + 5f * density, farY + 3.2f * density)
        canvas.drawOval(glowRect, effectFillPaint)

        // Crisp bright LED filament core
        effectFillPaint.color = withAlpha(0xFFFDF5, (195f * strength).toInt())
        glowRect.set(nearX - 4f * density, nearY - 2f * density, nearX + 4f * density, nearY + 2f * density)
        canvas.drawOval(glowRect, effectFillPaint)
        glowRect.set(farX - 2.6f * density, farY - 1.6f * density, farX + 2.6f * density, farY + 1.6f * density)
        canvas.drawOval(glowRect, effectFillPaint)
    }

    private fun drawBrakeWashBehind(
        canvas: Canvas,
        floorY: Float,
        anchors: CarAnchors,
        intensity: Float
    ) {
        val tailX = dstRect.left + dstRect.width() * anchors.tailX
        val tailY = dstRect.top + dstRect.height() * anchors.tailY
        val spread = (dstRect.width() * 0.22f).coerceAtLeast(36f * density)
        val backX = (tailX - spread).coerceAtLeast(4f * density)

        val dayBoost = if (state.themeMode == ThemeMode.DAY) 1.3f else 1.0f
        val brakeKey = (tailX.toInt().toLong() shl 40) xor
            (backX.toInt().toLong() shl 20) xor
            ((intensity * 100f).toInt().toLong()) xor
            (if (state.themeMode == ThemeMode.DAY) 1L else 0L)
        if (brakeKey != cachedBrakeKey || cachedBrakeShader == null) {
            cachedBrakeKey = brakeKey
            cachedBrakeShader = LinearGradient(
                tailX, tailY, backX, tailY,
                intArrayOf(
                    withAlpha(0xFF3B30, (112f * intensity * dayBoost).toInt()),
                    withAlpha(0xEF4444, (44f * intensity * dayBoost).toInt()),
                    withAlpha(0xEF4444, 0)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        // Rearward red brake glow fading smoothly to 0% alpha
        effectFillPaint.color = 0xFFFFFFFF.toInt()
        effectFillPaint.shader = cachedBrakeShader
        beamPath.reset()
        beamPath.moveTo(tailX + 2f * density, tailY - 5f * density)
        beamPath.lineTo(backX, (tailY - 16f * density).coerceAtLeast(6f * density))
        beamPath.lineTo(backX, (tailY + 26f * density).coerceAtMost(floorY))
        beamPath.lineTo(tailX + 2f * density, tailY + 9f * density)
        beamPath.close()
        canvas.drawPath(beamPath, effectFillPaint)

        // Subtle fading red brake reflection on studio floor behind rear tire
        glowRect.set(
            (dstRect.left - spread * 0.85f).coerceAtLeast(4f * density),
            floorY - 4f * density,
            dstRect.left + dstRect.width() * 0.14f,
            floorY + 3.5f * density
        )
        canvas.drawOval(glowRect, effectFillPaint)
        effectFillPaint.shader = null
    }

    private fun drawBrakeCore(canvas: Canvas, anchors: CarAnchors, intensity: Float) {
        val tailX = dstRect.left + dstRect.width() * anchors.tailX
        val tailY = dstRect.top + dstRect.height() * anchors.tailY

        effectFillPaint.color = withAlpha(0xEF4444, (96f * intensity).toInt())
        glowRect.set(tailX - 6f * density, tailY - 8f * density, tailX + 5f * density, tailY + 8f * density)
        canvas.drawOval(glowRect, effectFillPaint)

        effectFillPaint.color = withAlpha(0xFF3B30, (230f * intensity).toInt())
        glowRect.set(tailX - 2.6f * density, tailY - 4.5f * density, tailX + 2.6f * density, tailY + 4.5f * density)
        canvas.drawOval(glowRect, effectFillPaint)
    }

    private fun drawObdHealthCallout(
        canvas: Canvas,
        w: Float,
        marginX: Float,
        floorY: Float,
        anchors: CarAnchors,
        alert: VehicleHealthAlert
    ) {
        val text = when (alert.kind) {
            HealthKind.OVERHEAT -> {
                val tempDisp = UnitFormatter.celsiusToDisplay((alert.valueC ?: 102).toDouble(), state.unitSystem)
                "OVERHEAT $tempDisp${UnitFormatter.tempUnit(state.unitSystem)}"
            }
            HealthKind.LOW_BATTERY -> String.format(Locale.US, "LOW BATT %.1fV", alert.voltageV ?: 11.5f)
            HealthKind.HIGH_VOLTAGE -> String.format(Locale.US, "HIGH VOLT %.1fV", alert.voltageV ?: 15.2f)
            HealthKind.DTC_FAULT -> "${alert.dtcCount} ${if (alert.dtcCount == 1) "DTC FAULT" else "DTC FAULTS"}"
        }

        val accent = if (alert.severity == HealthSeverity.RED) palette.alertRed else palette.accentAmber
        val hoodX = dstRect.left + dstRect.width() * anchors.hoodX
        val hoodY = dstRect.top + dstRect.height() * anchors.hoodY

        calloutTextPaint.textSize = 10.5f * density
        calloutTextPaint.color = accent
        val padH = 7f * density
        val textW = calloutTextPaint.measureText(text)
        val pillW = textW + padH * 2f
        val pillH = 20f * density

        val pillRight = (w - marginX).coerceAtLeast(marginX + pillW)
        val pillLeft = (pillRight - pillW).coerceAtLeast(marginX)
        val pillTop = (8f * density).coerceAtMost((floorY - pillH - 8f * density).coerceAtLeast(4f * density))
        val pillBottom = pillTop + pillH
        val pillMidY = (pillTop + pillBottom) * 0.5f

        // Crisp 2-segment angled leader line from engine bay node to callout pill
        val elbowX = (pillLeft - 10f * density).coerceAtLeast(hoodX + 6f * density)
        linePaint.color = accent
        linePaint.strokeWidth = 1.2f * density
        canvas.drawLine(hoodX, hoodY, elbowX, pillMidY, linePaint)
        canvas.drawLine(elbowX, pillMidY, pillLeft, pillMidY, linePaint)

        // Engine bay target node (crisp square)
        val nodeR = 2.6f * density
        effectFillPaint.color = accent
        canvas.drawRect(hoodX - nodeR, hoodY - nodeR, hoodX + nodeR, hoodY + nodeR, effectFillPaint)

        // Diagnostic pill box
        badgeRect.set(pillLeft, pillTop, pillRight, pillBottom)
        effectFillPaint.color = palette.bg
        canvas.drawRoundRect(badgeRect, 2f * density, 2f * density, effectFillPaint)
        calloutBorderPaint.color = accent
        calloutBorderPaint.strokeWidth = 1f * density
        canvas.drawRoundRect(badgeRect, 2f * density, 2f * density, calloutBorderPaint)

        val textBaseline = pillMidY - (calloutTextPaint.descent() + calloutTextPaint.ascent()) * 0.5f
        canvas.drawText(text, pillLeft + padH, textBaseline, calloutTextPaint)
    }

    private fun drawModelTag(canvas: Canvas, x: Float, y: Float) {
        val tag = state.customVehicleName.trim().ifBlank { state.carStyle.label }.uppercase(Locale.US)
        labelPaint.color = palette.textMuted
        labelPaint.textSize = 10.5f * density
        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(tag, x, y, labelPaint)
    }

    private fun drawBrakeTag(canvas: Canvas, rightX: Float, y: Float) {
        labelPaint.color = palette.alertRed
        labelPaint.textSize = 10.5f * density
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("BRAKE", rightX, y, labelPaint)
    }

    private fun withAlpha(rgbColor: Int, alpha: Int): Int {
        val a = alpha.coerceIn(0, 255)
        return (a shl 24) or (rgbColor and 0x00FFFFFF)
    }
}
