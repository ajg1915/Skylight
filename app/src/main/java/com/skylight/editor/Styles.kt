package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import kotlin.math.cos
import kotlin.math.sin

/** Photoshop layer styles (fx). Sizes are in canvas pixels. */
data class LayerStyle(
    val shadowOn: Boolean = false,
    val shadowColor: Int = Color.BLACK,
    val shadowOpacity: Float = 0.75f,
    val shadowAngle: Float = 135f,
    val shadowDistance: Float = 12f,
    val shadowSize: Float = 12f,

    val strokeOn: Boolean = false,
    val strokeColor: Int = Color.BLACK,
    val strokeSize: Float = 6f,

    val glowOn: Boolean = false,
    val glowColor: Int = 0xFFFFF2A8.toInt(),
    val glowOpacity: Float = 0.8f,
    val glowSize: Float = 24f,

    val innerShadowOn: Boolean = false,
    val innerShadowColor: Int = Color.BLACK,
    val innerShadowOpacity: Float = 0.7f,
    val innerShadowDistance: Float = 6f,
    val innerShadowSize: Float = 10f,

    val bevelOn: Boolean = false,
    val bevelDepth: Float = 6f,
    val bevelSoften: Float = 6f,

    val overlayOn: Boolean = false,
    val overlayColor: Int = 0xFFFF5910.toInt(),
    val overlayOpacity: Float = 1f,
) {
    val any: Boolean get() = shadowOn || strokeOn || glowOn || innerShadowOn || bevelOn || overlayOn
}

object StyleRenderer {

    /** Blurred, offset copy of [alpha] tinted [color]. */
    private fun tintedAlpha(src: Bitmap, color: Int, blur: Float, dx: Float, dy: Float, opacity: Float, w: Int, h: Int): Bitmap {
        val off = IntArray(2)
        val p = Paint().apply { if (blur > 0.5f) maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) }
        val a = src.extractAlpha(p, off)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(a, off[0] + dx, off[1] + dy, Paint().apply {
            this.color = color
            alpha = (opacity * 255).toInt().coerceIn(0, 255)
        })
        a.recycle()
        return out
    }

    /** Grows the shape outward by about [size] pixels (for strokes). */
    private fun dilated(src: Bitmap, color: Int, size: Float, w: Int, h: Int): Bitmap {
        val blurred = tintedAlpha(src, Color.BLACK, size, 0f, 0f, 1f, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // Push any alpha above ~1/6 to full: a cheap way to thicken the edge.
        val boost = ColorMatrix(floatArrayOf(
            0f, 0f, 0f, 0f, Color.red(color).toFloat(),
            0f, 0f, 0f, 0f, Color.green(color).toFloat(),
            0f, 0f, 0f, 0f, Color.blue(color).toFloat(),
            0f, 0f, 0f, 6f, -40f,
        ))
        Canvas(out).drawBitmap(blurred, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(boost) })
        blurred.recycle()
        return out
    }

    /** Shadow cast inside the shape (used for inner shadow and bevel). */
    private fun innerShadow(src: Bitmap, color: Int, blur: Float, dx: Float, dy: Float, opacity: Float, w: Int, h: Int): Bitmap {
        // Inverse of the shape, blurred and offset, kept only inside the shape.
        val inv = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(inv)
        c.drawColor(Color.BLACK)
        c.drawBitmap(src, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        val shadow = tintedAlpha(inv, color, blur, dx, dy, opacity, w, h)
        inv.recycle()
        Canvas(shadow).drawBitmap(src, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return shadow
    }

    /**
     * Full styled result of a layer (before layer opacity/blend).
     * [fill] fades the pixels only, like Photoshop's Fill.
     */
    fun render(src: Bitmap, style: LayerStyle, fill: Float): Bitmap {
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        if (style.shadowOn) {
            val rad = Math.toRadians(style.shadowAngle.toDouble())
            val dx = (-cos(rad) * style.shadowDistance).toFloat()
            val dy = (sin(rad) * style.shadowDistance).toFloat()
            val s = tintedAlpha(src, style.shadowColor, style.shadowSize, dx, dy, style.shadowOpacity, w, h)
            c.drawBitmap(s, 0f, 0f, null); s.recycle()
        }
        if (style.glowOn) {
            val g = tintedAlpha(src, style.glowColor, style.glowSize, 0f, 0f, style.glowOpacity, w, h)
            c.drawBitmap(g, 0f, 0f, Paint().apply { blendMode = android.graphics.BlendMode.SCREEN })
            g.recycle()
        }
        if (style.strokeOn) {
            val s = dilated(src, style.strokeColor, style.strokeSize, w, h)
            c.drawBitmap(s, 0f, 0f, null); s.recycle()
        }

        // The layer's own pixels, plus effects that live inside the shape.
        val body = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val bc = Canvas(body)
        bc.drawBitmap(src, 0f, 0f, null)
        if (style.overlayOn) {
            bc.drawBitmap(src, 0f, 0f, Paint().apply {
                colorFilter = PorterDuffColorFilter(style.overlayColor, PorterDuff.Mode.SRC_IN)
                alpha = (style.overlayOpacity * 255).toInt().coerceIn(0, 255)
            })
        }
        // Fill fades the pixels; inner effects stay at full strength.
        if (fill < 0.999f) {
            val faded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(faded).drawBitmap(body, 0f, 0f, Paint().apply { alpha = (fill * 255).toInt().coerceIn(0, 255) })
            body.recycle()
            c.drawBitmap(faded, 0f, 0f, null)
            faded.recycle()
        } else {
            c.drawBitmap(body, 0f, 0f, null)
            body.recycle()
        }
        if (style.innerShadowOn) {
            val d = style.innerShadowDistance
            val s = innerShadow(src, style.innerShadowColor, style.innerShadowSize, d * 0.7f, d * 0.7f, style.innerShadowOpacity, w, h)
            c.drawBitmap(s, 0f, 0f, null); s.recycle()
        }
        if (style.bevelOn) {
            val d = style.bevelDepth
            val hi = innerShadow(src, Color.WHITE, style.bevelSoften, d, d, 0.75f, w, h)
            val lo = innerShadow(src, Color.BLACK, style.bevelSoften, -d, -d, 0.6f, w, h)
            c.drawBitmap(hi, 0f, 0f, Paint().apply { blendMode = android.graphics.BlendMode.SCREEN })
            c.drawBitmap(lo, 0f, 0f, Paint().apply { blendMode = android.graphics.BlendMode.MULTIPLY })
            hi.recycle(); lo.recycle()
        }
        return out
    }
}
