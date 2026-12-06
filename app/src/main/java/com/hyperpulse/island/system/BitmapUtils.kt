package com.hyperpulse.island.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.content.Context
import androidx.core.graphics.ColorUtils
import kotlin.math.max

object BitmapUtils {

    fun drawableToBitmap(drawable: Drawable?, maxSizePx: Int = 144): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return scaleBitmapIfNeeded(drawable.bitmap, maxSizePx)
        }
        val intrinsicW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
        val intrinsicH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
        val scale = maxSizePx.toFloat() / max(intrinsicW, intrinsicH).toFloat()
        val targetW = (intrinsicW * minOf(1f, scale)).toInt().coerceAtLeast(1)
        val targetH = (intrinsicH * minOf(1f, scale)).toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, targetW, targetH)
        drawable.draw(canvas)
        return bitmap
    }

    fun iconToBitmap(context: Context, icon: Icon?, maxSizePx: Int = 120): Bitmap? {
        if (icon == null) return null
        return runCatching {
            val drawable = icon.loadDrawable(context)
            drawableToBitmap(drawable, maxSizePx)
        }.getOrNull()
    }

    fun scaleBitmapIfNeeded(source: Bitmap, maxSizePx: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxSizePx) return source
        val ratio = maxSizePx.toFloat() / largest.toFloat()
        val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    fun extractAccentColor(bitmap: Bitmap?, fallbackArgb: Long = 0xFF38BDF8L): Long {
        if (bitmap == null || bitmap.isRecycled) return fallbackArgb
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return fallbackArgb

        val stepX = max(1, w / 8)
        val stepY = max(1, h / 8)
        var bestColor = fallbackArgb.toInt()
        var bestScore = -1f
        val hsl = FloatArray(3)

        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha > 180) {
                    ColorUtils.colorToHSL(pixel, hsl)
                    val sat = hsl[1]
                    val light = hsl[2]
                    // Prefer vivid mid-brightness colors that pop on dark HyperIsland pill
                    val score = sat * (1f - kotlin.math.abs(light - 0.55f) * 1.4f)
                    if (score > bestScore && light in 0.22f..0.85f && sat > 0.25f) {
                        bestScore = score
                        bestColor = pixel
                    }
                }
                x += stepX
            }
            y += stepY
        }

        if (bestScore < 0.12f) return fallbackArgb
        // Boost saturation/lightness slightly so accent remains visible against pitch-black capsule
        ColorUtils.colorToHSL(bestColor, hsl)
        hsl[1] = hsl[1].coerceAtLeast(0.55f)
        hsl[2] = hsl[2].coerceIn(0.52f, 0.72f)
        val boosted = ColorUtils.HSLToColor(hsl)
        return (boosted.toLong() and 0xFFFFFFFFL) or 0xFF000000L
    }
}
