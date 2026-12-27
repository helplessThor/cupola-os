package com.cupolaos.launcher.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemePalette
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.DashboardState
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Studio-lit 3/4-perspective 3D-ish vehicle renderer supporting 5 customizable body styles:
 * - HATCH_3D (Modern Compact Hatchback — Public F-Droid default)
 * - SEDAN_3D (Modern Touring Sedan)
 * - SUV_3D (Modern SUV / Crossover)
 * - TRUCK_3D (Crew-Cab Pickup Truck)
 * - EON_MAGNA (Hyundai Eon Magna+ Red Passion — Personal default)
 * Plus user-customizable model name badge, dynamic metallic paint shading, and custom gallery photo.
 * Zero allocations inside onDraw(), zero blurs/drop shadows.
 */
class CarSilhouetteView(context: Context) : View(context) {
    private var state: DashboardState = DashboardState()
    private var palette: ThemePalette = ThemeTokens.NIGHT
    private val density = context.resources.displayMetrics.density

    private var paintHighlight = 0xFF60A5FA.toInt()
    private var paintBase = 0xFF3B82F6.toInt()
    private var paintMidShadow = 0xFF2563EB.toInt()
    private var paintDeepShadow = 0xFF1E3A8A.toInt()
    private var paintCrease = 0xFF93C5FD.toInt()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        letterSpacing = 0.10f
    }

    private val bodyPath = Path()
    private val facetPath = Path()
    private val glassPath = Path()
    private val detailPath = Path()
    private val shadowPath = Path()
    private val ovalRect = RectF()
    private val srcRect = Rect()
    private val dstRect = RectF()

    init {
        recomputePaintTones(state.carColorHex)
    }

    fun updateState(newState: DashboardState) {
        state = newState
        palette = ThemeTokens.paletteFor(newState.themeMode)
        recomputePaintTones(newState.carColorHex)
        invalidate()
    }

    private fun recomputePaintTones(baseHex: Int) {
        paintBase = baseHex or (0xFF shl 24)
        paintHighlight = scaleColor(paintBase, 1.22f, 18)
        paintCrease = scaleColor(paintBase, 1.38f, 34)
        paintMidShadow = scaleColor(paintBase, 0.72f, 0)
        paintDeepShadow = scaleColor(paintBase, 0.44f, 0)
    }

    private fun scaleColor(color: Int, factor: Float, add: Int): Int {
        val r = (Color.red(color) * factor + add).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor + add).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor + add).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgPaint.color = palette.surface
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Custom user gallery vehicle photo / PNG silhouette
        val photo = state.carPhotoBitmap
        if (photo != null && !photo.isRecycled) {
            val pad = 8f * density
            dstRect.set(pad, pad, w - pad, h - pad - 14f * density)
            srcRect.set(0, 0, photo.width, photo.height)
            canvas.drawBitmap(photo, srcRect, dstRect, null)
            linePaint.color = palette.divider
            linePaint.strokeWidth = 1f * density
            canvas.drawRect(dstRect, linePaint)
            drawModelTag(canvas, 20f * density, h - 4f * density)
            return
        }

        // Precision bulkhead studio floor line & scale ticks
        val floorY = h * 0.83f
        val marginX = 20f * density
        linePaint.color = palette.divider
        linePaint.strokeWidth = 1f * density
        canvas.drawLine(marginX, floorY, w - marginX, floorY, linePaint)

        val tickCount = 12
        val span = (w - marginX * 2f)
        for (i in 0..tickCount) {
            val tx = marginX + span * (i.toFloat() / tickCount)
            val th = if (i % 3 == 0) 5f * density else 2.5f * density
            canvas.drawLine(tx, floorY, tx, floorY + th, linePaint)
        }

        val maxH = (floorY - 8f * density).coerceAtLeast(40f)
        val aspect = when (state.carStyle) {
            CarBodyStyle.SEDAN_3D, CarBodyStyle.TRUCK_3D -> 2.38f
            CarBodyStyle.SUV_3D -> 2.18f
            else -> 2.15f
        }
        val carW = (w * 0.74f).coerceAtMost(maxH * aspect)
        val carH = carW / aspect
        val l = (w - carW) * 0.5f
        val t = floorY - carH + 2f * density

        when (state.carStyle) {
            CarBodyStyle.EON_MAGNA -> drawEonMagna3D(canvas, l, t, carW, carH)
            CarBodyStyle.HATCH_3D -> drawModernHatch3D(canvas, l, t, carW, carH)
            CarBodyStyle.SEDAN_3D -> drawModernSedan3D(canvas, l, t, carW, carH)
            CarBodyStyle.SUV_3D -> drawModernSuv3D(canvas, l, t, carW, carH)
            CarBodyStyle.TRUCK_3D -> drawPickupTruck3D(canvas, l, t, carW, carH)
        }

        drawModelTag(canvas, marginX, h - 5f * density)
    }

    private fun drawModelTag(canvas: Canvas, x: Float, y: Float) {
        val tag = state.customVehicleName.trim().ifBlank { state.carStyle.label }.uppercase(Locale.US)
        labelPaint.color = palette.textMuted
        labelPaint.textSize = 10.5f * density
        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(tag, x, y, labelPaint)
    }

    private fun drawStudioShadowAndFarTire(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        shadowPath.reset()
        shadowPath.moveTo(x(0.08f), y(0.91f))
        shadowPath.lineTo(x(0.24f), y(0.95f))
        shadowPath.lineTo(x(0.75f), y(0.99f))
        shadowPath.lineTo(x(0.95f), y(0.92f))
        shadowPath.lineTo(x(0.86f), y(0.86f))
        shadowPath.lineTo(x(0.14f), y(0.85f))
        shadowPath.close()
        fillPaint.color = if (state.themeMode == ThemeMode.DAY) 0x26000000 else 0x88000000.toInt()
        canvas.drawPath(shadowPath, fillPaint)

        ovalRect.set(x(0.79f), y(0.74f), x(0.91f), y(0.92f))
        fillPaint.color = 0xFF14161A.toInt()
        canvas.drawOval(ovalRect, fillPaint)
    }

    /** Sleek modern global 3D-ish compact hatchback (Golf / Swift / i20 / Civic Hatch style). */
    private fun drawModernHatch3D(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        drawStudioShadowAndFarTire(canvas, l, t, carW, carH)

        bodyPath.reset()
        bodyPath.moveTo(x(0.05f), y(0.72f))
        bodyPath.cubicTo(x(0.03f), y(0.56f), x(0.05f), y(0.36f), x(0.11f), y(0.18f)) // Fastback hatch rear
        bodyPath.lineTo(x(0.15f), y(0.12f)) // Roof spoiler edge
        bodyPath.cubicTo(x(0.28f), y(0.08f), x(0.44f), y(0.08f), x(0.54f), y(0.13f)) // Sleek low roofline
        bodyPath.lineTo(x(0.74f), y(0.33f)) // Raked windshield
        bodyPath.cubicTo(x(0.86f), y(0.36f), x(0.95f), y(0.45f), x(0.97f), y(0.58f)) // Sculpted hood & nose
        bodyPath.cubicTo(x(0.98f), y(0.68f), x(0.96f), y(0.78f), x(0.92f), y(0.83f))
        bodyPath.lineTo(x(0.74f), y(0.86f))
        bodyPath.lineTo(x(0.56f), y(0.83f))
        bodyPath.lineTo(x(0.25f), y(0.79f))
        bodyPath.lineTo(x(0.08f), y(0.76f))
        bodyPath.close()
        fillPaint.color = paintBase
        canvas.drawPath(bodyPath, fillPaint)

        // Roof & hood highlight planes
        drawRoofAndHoodHighlights(canvas, l, t, carW, carH, roofStart = 0.14f, roofEnd = 0.53f, hoodStart = 0.61f)
        // Lower rocker shadow
        drawLowerSideShadow(canvas, l, t, carW, carH)

        // Sharp shoulder crease
        strokePaint.color = paintCrease
        strokePaint.strokeWidth = 1.6f * density
        detailPath.reset()
        detailPath.moveTo(x(0.64f), y(0.48f))
        detailPath.lineTo(x(0.09f), y(0.40f))
        canvas.drawPath(detailPath, strokePaint)

        // 3D Windshield & side greenhouse
        drawGreenhouse(canvas, l, t, carW, carH, cPillarX = 0.17f, roofEnd = 0.51f, wsBase = 0.63f)

        // Wide modern black grille + LED daytime running headlights
        facetPath.reset()
        facetPath.moveTo(x(0.81f), y(0.60f))
        facetPath.lineTo(x(0.96f), y(0.60f))
        facetPath.lineTo(x(0.94f), y(0.75f))
        facetPath.lineTo(x(0.79f), y(0.74f))
        facetPath.close()
        fillPaint.color = 0xFF101318.toInt()
        canvas.drawPath(facetPath, fillPaint)

        // Sharp angular LED headlight bar
        facetPath.reset()
        facetPath.moveTo(x(0.70f), y(0.49f))
        facetPath.lineTo(x(0.85f), y(0.53f))
        facetPath.lineTo(x(0.82f), y(0.58f))
        facetPath.lineTo(x(0.69f), y(0.54f))
        facetPath.close()
        fillPaint.color = 0xFFEAF3FF.toInt()
        canvas.drawPath(facetPath, fillPaint)

        // Rear LED tail-lamp
        fillPaint.color = 0xFFEF4444.toInt()
        canvas.drawRect(x(0.05f), y(0.39f), x(0.11f), y(0.47f), fillPaint)

        strokePaint.color = paintDeepShadow
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawPath(bodyPath, strokePaint)

        drawPerspectiveWheel(canvas, x(0.19f), y(0.755f), carW * 0.068f, carH * 0.180f)
        drawPerspectiveWheel(canvas, x(0.66f), y(0.785f), carW * 0.084f, carH * 0.205f)
    }

    /** Sleek 3D-ish 3-box Touring Sedan (Civic / City / Camry / 3-Series style). */
    private fun drawModernSedan3D(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        drawStudioShadowAndFarTire(canvas, l, t, carW, carH)

        bodyPath.reset()
        bodyPath.moveTo(x(0.03f), y(0.72f))
        bodyPath.lineTo(x(0.04f), y(0.46f)) // Trunk vertical face
        bodyPath.lineTo(x(0.17f), y(0.40f)) // Trunk deck
        bodyPath.lineTo(x(0.29f), y(0.15f)) // Fast rear glass
        bodyPath.cubicTo(x(0.38f), y(0.10f), x(0.50f), y(0.10f), x(0.57f), y(0.15f)) // Low coupe-like roof
        bodyPath.lineTo(x(0.73f), y(0.35f)) // Raked windshield
        bodyPath.cubicTo(x(0.86f), y(0.38f), x(0.95f), y(0.46f), x(0.98f), y(0.58f)) // Long hood
        bodyPath.cubicTo(x(0.98f), y(0.68f), x(0.96f), y(0.78f), x(0.92f), y(0.83f))
        bodyPath.lineTo(x(0.75f), y(0.86f))
        bodyPath.lineTo(x(0.57f), y(0.83f))
        bodyPath.lineTo(x(0.25f), y(0.79f))
        bodyPath.lineTo(x(0.07f), y(0.76f))
        bodyPath.close()
        fillPaint.color = paintBase
        canvas.drawPath(bodyPath, fillPaint)

        drawRoofAndHoodHighlights(canvas, l, t, carW, carH, roofStart = 0.29f, roofEnd = 0.56f, hoodStart = 0.62f)
        drawLowerSideShadow(canvas, l, t, carW, carH)

        // Continuous touring beltline crease
        strokePaint.color = paintCrease
        strokePaint.strokeWidth = 1.5f * density
        canvas.drawLine(x(0.05f), y(0.46f), x(0.68f), y(0.50f), strokePaint)

        drawGreenhouse(canvas, l, t, carW, carH, cPillarX = 0.24f, roofEnd = 0.54f, wsBase = 0.63f)

        // Wide low sporty grille + sleek LED headlamps
        facetPath.reset()
        facetPath.moveTo(x(0.82f), y(0.60f))
        facetPath.lineTo(x(0.97f), y(0.60f))
        facetPath.lineTo(x(0.95f), y(0.74f))
        facetPath.lineTo(x(0.80f), y(0.74f))
        facetPath.close()
        fillPaint.color = 0xFF101318.toInt()
        canvas.drawPath(facetPath, fillPaint)

        facetPath.reset()
        facetPath.moveTo(x(0.71f), y(0.51f))
        facetPath.lineTo(x(0.86f), y(0.54f))
        facetPath.lineTo(x(0.84f), y(0.58f))
        facetPath.lineTo(x(0.70f), y(0.55f))
        facetPath.close()
        fillPaint.color = 0xFFEAF3FF.toInt()
        canvas.drawPath(facetPath, fillPaint)

        fillPaint.color = 0xFFEF4444.toInt()
        canvas.drawRect(x(0.04f), y(0.47f), x(0.11f), y(0.53f), fillPaint)

        strokePaint.color = paintDeepShadow
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawPath(bodyPath, strokePaint)

        drawPerspectiveWheel(canvas, x(0.19f), y(0.755f), carW * 0.064f, carH * 0.185f)
        drawPerspectiveWheel(canvas, x(0.68f), y(0.785f), carW * 0.078f, carH * 0.210f)
    }

    /** Bold 3D-ish Modern SUV / Crossover (RAV4 / CR-V / Creta / Nexon style). */
    private fun drawModernSuv3D(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        drawStudioShadowAndFarTire(canvas, l, t, carW, carH)

        bodyPath.reset()
        bodyPath.moveTo(x(0.05f), y(0.70f))
        bodyPath.lineTo(x(0.05f), y(0.32f))
        bodyPath.lineTo(x(0.09f), y(0.10f)) // Upright D-pillar
        bodyPath.lineTo(x(0.57f), y(0.09f)) // Flat muscular SUV roof
        bodyPath.lineTo(x(0.73f), y(0.32f)) // Windshield
        bodyPath.lineTo(x(0.95f), y(0.38f)) // High flat hood
        bodyPath.lineTo(x(0.97f), y(0.56f)) // Upright SUV nose
        bodyPath.lineTo(x(0.95f), y(0.78f))
        bodyPath.lineTo(x(0.74f), y(0.83f))
        bodyPath.lineTo(x(0.56f), y(0.80f))
        bodyPath.lineTo(x(0.25f), y(0.76f))
        bodyPath.lineTo(x(0.08f), y(0.73f))
        bodyPath.close()
        fillPaint.color = paintBase
        canvas.drawPath(bodyPath, fillPaint)

        // Roof rails (SUV signature)
        strokePaint.color = 0xFFC0C8D4.toInt()
        strokePaint.strokeWidth = 2.0f * density
        canvas.drawLine(x(0.12f), y(0.08f), x(0.55f), y(0.08f), strokePaint)

        drawRoofAndHoodHighlights(canvas, l, t, carW, carH, roofStart = 0.10f, roofEnd = 0.56f, hoodStart = 0.62f)

        // Rugged dark wheel-arch cladding & lower rocker
        fillPaint.color = 0xFF1A1D24.toInt()
        canvas.drawRect(x(0.25f), y(0.72f), x(0.57f), y(0.79f), fillPaint)

        drawGreenhouse(canvas, l, t, carW, carH, cPillarX = 0.13f, roofEnd = 0.54f, wsBase = 0.62f)

        // Upright bold SUV grille + split LED headlights + skid plate
        facetPath.reset()
        facetPath.moveTo(x(0.81f), y(0.49f))
        facetPath.lineTo(x(0.96f), y(0.49f))
        facetPath.lineTo(x(0.95f), y(0.72f))
        facetPath.lineTo(x(0.79f), y(0.71f))
        facetPath.close()
        fillPaint.color = 0xFF101318.toInt()
        canvas.drawPath(facetPath, fillPaint)

        // Silver skid plate
        fillPaint.color = 0xFFB8C0CC.toInt()
        canvas.drawRect(x(0.80f), y(0.74f), x(0.94f), y(0.78f), fillPaint)

        // High LED headlamps
        fillPaint.color = 0xFFEAF3FF.toInt()
        canvas.drawRect(x(0.71f), y(0.46f), x(0.83f), y(0.51f), fillPaint)
        fillPaint.color = 0xFFEF4444.toInt()
        canvas.drawRect(x(0.05f), y(0.34f), x(0.10f), y(0.45f), fillPaint)

        strokePaint.color = paintDeepShadow
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawPath(bodyPath, strokePaint)

        drawPerspectiveWheel(canvas, x(0.185f), y(0.745f), carW * 0.072f, carH * 0.195f)
        drawPerspectiveWheel(canvas, x(0.665f), y(0.775f), carW * 0.088f, carH * 0.220f)
    }

    /** 3D-ish Crew-Cab Pickup Truck (F-150 / Tacoma / Hilux style for Western & global users). */
    private fun drawPickupTruck3D(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        drawStudioShadowAndFarTire(canvas, l, t, carW, carH)

        bodyPath.reset()
        bodyPath.moveTo(x(0.03f), y(0.69f))
        bodyPath.lineTo(x(0.03f), y(0.39f)) // Tailgate
        bodyPath.lineTo(x(0.32f), y(0.37f)) // Open cargo bed rail
        bodyPath.lineTo(x(0.33f), y(0.11f)) // Crew cab rear wall
        bodyPath.lineTo(x(0.61f), y(0.11f)) // Cab roof
        bodyPath.lineTo(x(0.74f), y(0.35f)) // Windshield
        bodyPath.lineTo(x(0.95f), y(0.39f)) // Tall flat truck hood
        bodyPath.lineTo(x(0.98f), y(0.57f)) // Bold vertical truck front
        bodyPath.lineTo(x(0.95f), y(0.78f))
        bodyPath.lineTo(x(0.75f), y(0.83f))
        bodyPath.lineTo(x(0.57f), y(0.80f))
        bodyPath.lineTo(x(0.24f), y(0.76f))
        bodyPath.lineTo(x(0.06f), y(0.72f))
        bodyPath.close()
        fillPaint.color = paintBase
        canvas.drawPath(bodyPath, fillPaint)

        // Dark cargo bed interior top edge
        fillPaint.color = 0xFF14171E.toInt()
        canvas.drawRect(x(0.04f), y(0.37f), x(0.32f), y(0.41f), fillPaint)

        drawRoofAndHoodHighlights(canvas, l, t, carW, carH, roofStart = 0.34f, roofEnd = 0.60f, hoodStart = 0.65f)
        drawLowerSideShadow(canvas, l, t, carW, carH)

        // Crew-cab greenhouse
        drawGreenhouse(canvas, l, t, carW, carH, cPillarX = 0.35f, roofEnd = 0.58f, wsBase = 0.65f)

        // Big rectangular truck grille + twin horizontal chrome bars + C-clamp headlights
        facetPath.reset()
        facetPath.moveTo(x(0.82f), y(0.47f))
        facetPath.lineTo(x(0.97f), y(0.47f))
        facetPath.lineTo(x(0.96f), y(0.71f))
        facetPath.lineTo(x(0.80f), y(0.70f))
        facetPath.close()
        fillPaint.color = 0xFF101318.toInt()
        canvas.drawPath(facetPath, fillPaint)

        strokePaint.color = 0xFFD8DEE9.toInt()
        strokePaint.strokeWidth = 2.0f * density
        canvas.drawLine(x(0.82f), y(0.55f), x(0.96f), y(0.55f), strokePaint)
        canvas.drawLine(x(0.81f), y(0.62f), x(0.96f), y(0.62f), strokePaint)

        fillPaint.color = 0xFFEAF3FF.toInt()
        canvas.drawRect(x(0.73f), y(0.46f), x(0.81f), y(0.55f), fillPaint)
        fillPaint.color = 0xFFF59E0B.toInt()
        canvas.drawRect(x(0.73f), y(0.55f), x(0.78f), y(0.59f), fillPaint)

        fillPaint.color = 0xFFEF4444.toInt()
        canvas.drawRect(x(0.03f), y(0.42f), x(0.07f), y(0.56f), fillPaint)

        strokePaint.color = paintDeepShadow
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawPath(bodyPath, strokePaint)

        drawPerspectiveWheel(canvas, x(0.175f), y(0.740f), carW * 0.068f, carH * 0.205f)
        drawPerspectiveWheel(canvas, x(0.680f), y(0.770f), carW * 0.082f, carH * 0.230f)
    }

    /** Bespoke 3/4-perspective Hyundai Eon Magna+ (Red Passion) — Personal flavor default. */
    private fun drawEonMagna3D(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        drawStudioShadowAndFarTire(canvas, l, t, carW, carH)

        bodyPath.reset()
        bodyPath.moveTo(x(0.06f), y(0.72f))
        bodyPath.cubicTo(x(0.03f), y(0.60f), x(0.04f), y(0.42f), x(0.08f), y(0.24f))
        bodyPath.quadTo(x(0.10f), y(0.14f), x(0.16f), y(0.11f))
        bodyPath.cubicTo(x(0.28f), y(0.06f), x(0.44f), y(0.06f), x(0.56f), y(0.11f))
        bodyPath.lineTo(x(0.77f), y(0.32f))
        bodyPath.cubicTo(x(0.88f), y(0.37f), x(0.95f), y(0.46f), x(0.97f), y(0.57f))
        bodyPath.cubicTo(x(0.98f), y(0.67f), x(0.96f), y(0.78f), x(0.92f), y(0.83f))
        bodyPath.lineTo(x(0.74f), y(0.87f))
        bodyPath.lineTo(x(0.56f), y(0.84f))
        bodyPath.lineTo(x(0.26f), y(0.80f))
        bodyPath.lineTo(x(0.09f), y(0.76f))
        bodyPath.close()
        fillPaint.color = paintBase
        canvas.drawPath(bodyPath, fillPaint)

        drawRoofAndHoodHighlights(canvas, l, t, carW, carH, roofStart = 0.15f, roofEnd = 0.55f, hoodStart = 0.63f)
        drawLowerSideShadow(canvas, l, t, carW, carH)

        // Signature Eon Fluidic Sculpture upward shoulder line + hood creases
        strokePaint.color = paintCrease
        strokePaint.strokeWidth = 1.6f * density
        detailPath.reset()
        detailPath.moveTo(x(0.60f), y(0.56f))
        detailPath.cubicTo(x(0.45f), y(0.52f), x(0.27f), y(0.47f), x(0.09f), y(0.39f))
        canvas.drawPath(detailPath, strokePaint)

        drawGreenhouse(canvas, l, t, carW, carH, cPillarX = 0.16f, roofEnd = 0.50f, wsBase = 0.64f)

        // Hexagonal Eon grille + Magna+ dual chrome slats + oval mark
        facetPath.reset()
        facetPath.moveTo(x(0.83f), y(0.57f))
        facetPath.lineTo(x(0.95f), y(0.57f))
        facetPath.lineTo(x(0.96f), y(0.66f))
        facetPath.lineTo(x(0.93f), y(0.75f))
        facetPath.lineTo(x(0.81f), y(0.74f))
        facetPath.lineTo(x(0.79f), y(0.65f))
        facetPath.close()
        fillPaint.color = 0xFF111317.toInt()
        canvas.drawPath(facetPath, fillPaint)

        strokePaint.color = 0xFFD8DEE9.toInt()
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawLine(x(0.82f), y(0.61f), x(0.95f), y(0.61f), strokePaint)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawLine(x(0.81f), y(0.66f), x(0.95f), y(0.66f), strokePaint)

        ovalRect.set(x(0.865f), y(0.585f), x(0.915f), y(0.630f))
        fillPaint.color = 0xFFE5E7EB.toInt()
        canvas.drawOval(ovalRect, fillPaint)

        // Swept-back teardrop Eon headlights
        facetPath.reset()
        facetPath.moveTo(x(0.69f), y(0.48f))
        facetPath.cubicTo(x(0.74f), y(0.47f), x(0.82f), y(0.51f), x(0.84f), y(0.56f))
        facetPath.cubicTo(x(0.80f), y(0.59f), x(0.73f), y(0.57f), x(0.69f), y(0.48f))
        facetPath.close()
        fillPaint.color = 0xFFE8F0FA.toInt()
        canvas.drawPath(facetPath, fillPaint)
        fillPaint.color = 0xFFF59E0B.toInt()
        canvas.drawCircle(x(0.72f), y(0.51f), carH * 0.018f, fillPaint)

        // Rear boomerang tail-lamp
        fillPaint.color = 0xFFFF3B30.toInt()
        canvas.drawRect(x(0.055f), y(0.33f), x(0.095f), y(0.50f), fillPaint)

        strokePaint.color = paintDeepShadow
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawPath(bodyPath, strokePaint)

        drawPerspectiveWheel(canvas, x(0.185f), y(0.755f), carW * 0.068f, carH * 0.175f)
        drawPerspectiveWheel(canvas, x(0.655f), y(0.790f), carW * 0.084f, carH * 0.205f)
    }

    private fun drawRoofAndHoodHighlights(
        canvas: Canvas,
        l: Float,
        t: Float,
        carW: Float,
        carH: Float,
        roofStart: Float,
        roofEnd: Float,
        hoodStart: Float
    ) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        facetPath.reset()
        facetPath.moveTo(x(roofStart), y(0.12f))
        facetPath.lineTo(x(roofEnd), y(0.12f))
        facetPath.lineTo(x(roofEnd - 0.05f), y(0.16f))
        facetPath.lineTo(x(roofStart), y(0.16f))
        facetPath.close()
        fillPaint.color = paintHighlight
        canvas.drawPath(facetPath, fillPaint)

        facetPath.reset()
        facetPath.moveTo(x(hoodStart), y(0.37f))
        facetPath.lineTo(x(0.76f), y(0.34f))
        facetPath.cubicTo(x(0.86f), y(0.39f), x(0.92f), y(0.45f), x(0.93f), y(0.52f))
        facetPath.cubicTo(x(0.84f), y(0.51f), x(0.73f), y(0.47f), x(hoodStart + 0.02f), y(0.42f))
        facetPath.close()
        canvas.drawPath(facetPath, fillPaint)
    }

    private fun drawLowerSideShadow(canvas: Canvas, l: Float, t: Float, carW: Float, carH: Float) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        facetPath.reset()
        facetPath.moveTo(x(0.07f), y(0.68f))
        facetPath.lineTo(x(0.27f), y(0.72f))
        facetPath.lineTo(x(0.57f), y(0.74f))
        facetPath.lineTo(x(0.57f), y(0.83f))
        facetPath.lineTo(x(0.26f), y(0.79f))
        facetPath.lineTo(x(0.08f), y(0.75f))
        facetPath.close()
        fillPaint.color = paintMidShadow
        canvas.drawPath(facetPath, fillPaint)

        facetPath.reset()
        facetPath.moveTo(x(0.26f), y(0.76f))
        facetPath.lineTo(x(0.57f), y(0.79f))
        facetPath.lineTo(x(0.57f), y(0.83f))
        facetPath.lineTo(x(0.26f), y(0.79f))
        facetPath.close()
        fillPaint.color = paintDeepShadow
        canvas.drawPath(facetPath, fillPaint)
    }

    private fun drawGreenhouse(
        canvas: Canvas,
        l: Float,
        t: Float,
        carW: Float,
        carH: Float,
        cPillarX: Float,
        roofEnd: Float,
        wsBase: Float
    ) {
        fun x(fx: Float) = l + carW * fx
        fun y(fy: Float) = t + carH * fy

        // Front angled windshield
        glassPath.reset()
        glassPath.moveTo(x(roofEnd + 0.02f), y(0.14f))
        glassPath.lineTo(x(roofEnd + 0.07f), y(0.14f))
        glassPath.lineTo(x(0.75f), y(0.33f))
        glassPath.lineTo(x(wsBase), y(0.36f))
        glassPath.close()
        fillPaint.color = 0xFF121824.toInt()
        canvas.drawPath(glassPath, fillPaint)

        // Windshield crisp studio reflection facet
        facetPath.reset()
        facetPath.moveTo(x(roofEnd + 0.05f), y(0.16f))
        facetPath.lineTo(x(roofEnd + 0.10f), y(0.19f))
        facetPath.lineTo(x(0.71f), y(0.33f))
        facetPath.lineTo(x(wsBase + 0.02f), y(0.34f))
        facetPath.close()
        fillPaint.color = 0x2EFFFFFF
        canvas.drawPath(facetPath, fillPaint)

        // Side windows
        glassPath.reset()
        glassPath.moveTo(x(cPillarX), y(0.36f))
        glassPath.lineTo(x(cPillarX + 0.02f), y(0.19f))
        glassPath.lineTo(x(roofEnd), y(0.16f))
        glassPath.lineTo(x(wsBase - 0.04f), y(0.38f))
        glassPath.close()
        fillPaint.color = 0xFF10151F.toInt()
        canvas.drawPath(glassPath, fillPaint)

        // B-pillar
        val bX = (cPillarX + roofEnd) * 0.54f
        fillPaint.color = 0xFF0A0C10.toInt()
        canvas.drawRect(x(bX), y(0.16f), x(bX + 0.028f), y(0.39f), fillPaint)

        // Body-colored wing mirror (ORVM)
        facetPath.reset()
        facetPath.moveTo(x(wsBase - 0.07f), y(0.35f))
        facetPath.quadTo(x(wsBase - 0.01f), y(0.32f), x(wsBase), y(0.37f))
        facetPath.quadTo(x(wsBase - 0.01f), y(0.41f), x(wsBase - 0.07f), y(0.40f))
        facetPath.close()
        fillPaint.color = paintHighlight
        canvas.drawPath(facetPath, fillPaint)
    }

    private fun drawPerspectiveWheel(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        ovalRect.set(cx - rx * 1.15f, cy - ry * 1.12f, cx + rx * 1.12f, cy + ry * 0.85f)
        fillPaint.color = 0xFF0A0B0E.toInt()
        canvas.drawArc(ovalRect, 180f, 180f, true, fillPaint)

        ovalRect.set(cx - rx * 1.10f, cy - ry, cx + rx * 0.96f, cy + ry)
        fillPaint.color = 0xFF14161B.toInt()
        canvas.drawOval(ovalRect, fillPaint)

        ovalRect.set(cx - rx * 0.96f, cy - ry * 0.98f, cx + rx, cy + ry * 0.98f)
        fillPaint.color = 0xFF20242C.toInt()
        canvas.drawOval(ovalRect, fillPaint)

        ovalRect.set(cx - rx * 0.66f, cy - ry * 0.68f, cx + rx * 0.72f, cy + ry * 0.68f)
        fillPaint.color = 0xFF111317.toInt()
        canvas.drawOval(ovalRect, fillPaint)

        ovalRect.set(cx - rx * 0.64f, cy - ry * 0.66f, cx + rx * 0.70f, cy + ry * 0.66f)
        strokePaint.color = 0xFFD0D6E0.toInt()
        strokePaint.strokeWidth = 2.0f * density
        canvas.drawOval(ovalRect, strokePaint)

        val hubCx = cx + rx * 0.03f
        strokePaint.color = 0xFFB8C0CC.toInt()
        strokePaint.strokeWidth = 1.8f * density
        for (i in 0 until 5) {
            val angle = Math.toRadians(i * 72.0 - 18.0)
            val ex = hubCx + (rx * 0.60f * cos(angle)).toFloat()
            val ey = cy + (ry * 0.60f * sin(angle)).toFloat()
            canvas.drawLine(hubCx, cy, ex, ey, strokePaint)
        }

        ovalRect.set(hubCx - rx * 0.18f, cy - ry * 0.18f, hubCx + rx * 0.18f, cy + ry * 0.18f)
        fillPaint.color = 0xFFE5E9F0.toInt()
        canvas.drawOval(ovalRect, fillPaint)
    }
}
