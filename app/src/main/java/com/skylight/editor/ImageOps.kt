package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.max

object ImageOps {

    // ---------------- Bounds ----------------

    /** Box around the non-transparent pixels, or null if the bitmap is empty. */
    fun contentBounds(bmp: Bitmap): RectF? {
        val w = bmp.width
        val h = bmp.height
        val row = IntArray(w)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var any = false
            for (x in 0 until w) {
                if ((row[x] ushr 24) > 8) {
                    any = true
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
            }
            if (any) {
                if (y < minY) minY = y
                maxY = y
            }
        }
        if (maxX < 0) return null
        return RectF(minX.toFloat(), minY.toFloat(), (maxX + 1).toFloat(), (maxY + 1).toFloat())
    }

    // ---------------- Masks ----------------

    fun newMask(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)

    fun maskFromPath(path: Path, w: Int, h: Int): Bitmap {
        val m = newMask(w, h)
        Canvas(m).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL })
        return m
    }

    fun fullMask(w: Int, h: Int): Bitmap = newMask(w, h).apply { eraseColor(Color.BLACK) }

    fun invertMask(mask: Bitmap): Bitmap {
        val out = fullMask(mask.width, mask.height)
        Canvas(out).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        return out
    }

    /** out = original outside the mask + modified inside the mask. */
    fun blendThroughMask(original: Bitmap, modified: Bitmap, mask: Bitmap): Bitmap {
        val out = original.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        val inside = modified.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(inside).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        Canvas(out).drawBitmap(inside, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) })
        inside.recycle()
        return out
    }

    /** Keeps only the part of [src] inside [mask]. */
    fun cutWithMask(src: Bitmap, mask: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    /** Clears the part of [src] inside [mask]. */
    fun clearWithMask(src: Bitmap, mask: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        return out
    }

    /**
     * Magic-wand style region: every pixel connected to (sx, sy) whose color is
     * within [tolerance] (0..255) of the start color. Returns an ALPHA_8 mask.
     */
    fun floodMask(src: Bitmap, sx: Int, sy: Int, tolerance: Int): Bitmap? {
        val w = src.width
        val h = src.height
        if (sx !in 0 until w || sy !in 0 until h) return null
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val target = px[sy * w + sx]
        val tr = (target shr 16) and 0xFF; val tg = (target shr 8) and 0xFF
        val tb = target and 0xFF; val ta = (target ushr 24)

        fun match(c: Int): Boolean {
            val a = c ushr 24
            if (ta < 16 && a < 16) return true // both basically transparent
            return abs(((c shr 16) and 0xFF) - tr) <= tolerance &&
                abs(((c shr 8) and 0xFF) - tg) <= tolerance &&
                abs((c and 0xFF) - tb) <= tolerance &&
                abs(a - ta) <= tolerance
        }

        val filled = ByteArray(w * h)
        val stack = IntArray(w * h / 4 + 1024)
        var sp = 0
        var stackArr = stack
        fun push(i: Int) {
            if (sp >= stackArr.size) stackArr = stackArr.copyOf(stackArr.size * 2)
            stackArr[sp++] = i
        }
        push(sy * w + sx)
        while (sp > 0) {
            val i = stackArr[--sp]
            val y = i / w
            var x = i % w
            // walk left
            while (x > 0 && filled[y * w + x - 1].toInt() == 0 && match(px[y * w + x - 1])) x--
            var spanUp = false
            var spanDown = false
            while (x < w) {
                val idx = y * w + x
                if (filled[idx].toInt() != 0 || !match(px[idx])) break
                filled[idx] = 1
                if (y > 0) {
                    val up = idx - w
                    val ok = filled[up].toInt() == 0 && match(px[up])
                    if (ok && !spanUp) { push(up); spanUp = true } else if (!ok) spanUp = false
                }
                if (y < h - 1) {
                    val dn = idx + w
                    val ok = filled[dn].toInt() == 0 && match(px[dn])
                    if (ok && !spanDown) { push(dn); spanDown = true } else if (!ok) spanDown = false
                }
                x++
            }
        }
        // Write mask as ARGB first (ALPHA_8 setPixels support is limited), then convert.
        for (i in px.indices) px[i] = if (filled[i].toInt() != 0) Color.BLACK else 0
        val argb = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val mask = argb.extractAlpha()
        argb.recycle()
        return mask
    }

    // ---------------- Paint bucket ----------------

    fun bucketFill(layerBmp: Bitmap, sx: Int, sy: Int, color: Int, tolerance: Int, selection: Bitmap?): Bitmap? {
        var region = floodMask(layerBmp, sx, sy, tolerance) ?: return null
        if (selection != null) region = cutMask(region, selection)
        val fillLayer = Bitmap.createBitmap(layerBmp.width, layerBmp.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(fillLayer)
        c.drawBitmap(region, 0f, 0f, Paint().apply { this.color = color })
        val out = layerBmp.copy(Bitmap.Config.ARGB_8888, true)
        // Replace pixels in the region with the fill color.
        Canvas(out).drawBitmap(region, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        Canvas(out).drawBitmap(fillLayer, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) })
        fillLayer.recycle()
        return out
    }

    /** Intersection of two masks. */
    fun cutMask(a: Bitmap, b: Bitmap): Bitmap {
        val out = a.copy(Bitmap.Config.ALPHA_8, true)
        Canvas(out).drawBitmap(b, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    // ---------------- Gradient ----------------

    enum class GradientType(val label: String) { Linear("Linear"), Radial("Radial") }

    fun drawGradient(
        layerBmp: Bitmap, x0: Float, y0: Float, x1: Float, y1: Float,
        c0: Int, c1: Int, type: GradientType, selection: Bitmap?,
    ): Bitmap {
        val g = Bitmap.createBitmap(layerBmp.width, layerBmp.height, Bitmap.Config.ARGB_8888)
        val shader: Shader = if (type == GradientType.Linear) {
            LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP)
        } else {
            val r = max(1f, kotlin.math.hypot(x1 - x0, y1 - y0))
            RadialGradient(x0, y0, r, c0, c1, Shader.TileMode.CLAMP)
        }
        Canvas(g).drawPaint(Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        val out = layerBmp.copy(Bitmap.Config.ARGB_8888, true)
        val masked = if (selection != null) cutWithMask(g, selection).also { g.recycle() } else g
        Canvas(out).drawBitmap(masked, 0f, 0f, null)
        masked.recycle()
        return out
    }

    // ---------------- Shapes ----------------

    enum class ShapeType(val label: String) { Rect("Rectangle"), Round("Rounded"), Ellipse("Ellipse"), Line("Line") }

    fun drawShape(
        canvas: Canvas, type: ShapeType, x0: Float, y0: Float, x1: Float, y1: Float,
        fill: Boolean, color: Int, strokeWidth: Float,
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = if (fill && type != ShapeType.Line) Paint.Style.FILL else Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val r = RectF(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1))
        when (type) {
            ShapeType.Rect -> canvas.drawRect(r, p)
            ShapeType.Round -> {
                val rad = minOf(r.width(), r.height()) * 0.18f
                canvas.drawRoundRect(r, rad, rad, p)
            }
            ShapeType.Ellipse -> canvas.drawOval(r, p)
            ShapeType.Line -> canvas.drawLine(x0, y0, x1, y1, p)
        }
    }

    // ---------------- Color matrix helpers ----------------

    fun applyMatrix(src: Bitmap, m: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }

    // ---------------- Pixel sampling ----------------

    fun pixelAt(bmp: Bitmap, x: Int, y: Int): Int? =
        if (x in 0 until bmp.width && y in 0 until bmp.height) bmp.getPixel(x, y) else null
}
