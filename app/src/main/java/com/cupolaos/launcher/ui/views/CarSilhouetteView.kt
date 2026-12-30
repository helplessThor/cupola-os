package com.cupolaos.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.cupolaos.launcher.R
import com.cupolaos.launcher.data.CarBodyStyle
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemePalette
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.DashboardState
import java.util.Locale

/**
 * Photorealistic 3D studio vehicle renderer backed by compact alpha-transparent WebP assets
 * (only the active model is decoded into memory -> ~0.6 MB RAM, zero allocations inside onDraw).
 * Supports 5 studio-lit 3/4-perspective 3D models, subtle real-time metallic paint tinting,
 * custom user vehicle model label, and custom gallery photo import.
 */
class CarSilhouetteView(context: Context) : View(context) {
    private var state: DashboardState = DashboardState()
    private var palette: ThemePalette = ThemeTokens.NIGHT
    private val density = context.resources.displayMetrics.density

    private var loadedStyle: CarBodyStyle? = null
    private var cachedCarBitmap: Bitmap? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        letterSpacing = 0.10f
    }

    private val srcRect = Rect()
    private val dstRect = RectF()
    private val shadowRect = RectF()

    fun updateState(newState: DashboardState) {
        state = newState
        palette = ThemeTokens.paletteFor(newState.themeMode)
        ensureCarBitmapLoaded(newState.carStyle)
        updatePaintTintFilter(newState.carStyle, newState.carColorHex)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        recycleCachedCar()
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
        // Keep photorealistic studio finishes completely untouched for their natural defaults
        val isNaturalDefault = when (style) {
            CarBodyStyle.EON_MAGNA -> rgb == 0xC41E2A
            else -> rgb == 0x94A3B8 || rgb == 0xE5E7EB || rgb == 0x475569
        }
        if (isNaturalDefault) {
            bitmapPaint.colorFilter = null
            return
        }

        // Subtle studio metallic hue blend (32% tint) preserving specular highlights, tires, and glass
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

        // Precision bulkhead studio floor line & scale ticks
        val floorY = h * 0.85f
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

            // Grounded flat studio contact shadow under tires
            shadowRect.set(
                left + drawW * 0.08f,
                floorY - drawH * 0.11f,
                left + drawW * 0.92f,
                floorY + drawH * 0.06f
            )
            shadowPaint.color = if (state.themeMode == ThemeMode.DAY) 0x24000000 else 0x8A000000.toInt()
            canvas.drawOval(shadowRect, shadowPaint)

            srcRect.set(0, 0, bmp.width, bmp.height)
            dstRect.set(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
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
}
