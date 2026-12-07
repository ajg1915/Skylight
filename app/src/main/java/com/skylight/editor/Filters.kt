package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Photoshop's Filter menu (the common ones). */
enum class FilterKind(val label: String, val params: List<AdjParam>) {
    GaussianBlur("Gaussian Blur", listOf(AdjParam("radius", "Radius", 1f, 80f, 8f))),
    MotionBlur("Motion Blur", listOf(AdjParam("angle", "Angle", -90f, 90f, 0f), AdjParam("distance", "Distance", 2f, 200f, 30f))),
    ZoomBlur("Zoom Blur", listOf(AdjParam("amount", "Amount", 1f, 60f, 15f))),
    UnsharpMask("Unsharp Mask", listOf(AdjParam("amount", "Amount", 10f, 300f, 100f), AdjParam("radius", "Radius", 1f, 20f, 3f))),
    AddNoise("Add Noise", listOf(AdjParam("amount", "Amount", 1f, 100f, 15f), AdjParam("mono", "Monochrome (0/1)", 0f, 1f, 1f))),
    ReduceNoise("Reduce Noise", listOf(AdjParam("strength", "Strength", 1f, 10f, 4f))),
    Mosaic("Mosaic", listOf(AdjParam("cell", "Cell size", 2f, 120f, 16f))),
    Emboss("Emboss", listOf(AdjParam("height", "Height", 1f, 10f, 2f), AdjParam("amount", "Amount", 10f, 300f, 100f))),
    FindEdges("Find Edges", emptyList()),
    DiffuseGlow("Diffuse Glow", listOf(AdjParam("glow", "Glow amount", 0f, 100f, 40f), AdjParam("radius", "Radius", 2f, 60f, 18f))),
    Oil("Oil Paint", listOf(AdjParam("radius", "Brush size", 1f, 6f, 3f))),
    Vignette("Lens Vignette", listOf(AdjParam("amount", "Amount", 0f, 100f, 60f), AdjParam("size", "Midpoint", 10f, 100f, 55f)));

    fun defaults(): Map<String, Float> = params.associate { it.key to it.default }
}

object Filters {

    fun apply(src: Bitmap, kind: FilterKind, p: Map<String, Float>): Bitmap {
        fun v(k: String) = p[k] ?: kind.params.first { it.key == k }.default
        return when (kind) {
            FilterKind.GaussianBlur -> gaussian(src, v("radius"))
            FilterKind.MotionBlur -> motionBlur(src, v("angle"), v("distance"))
            FilterKind.ZoomBlur -> zoomBlur(src, v("amount"))
            FilterKind.UnsharpMask -> unsharp(src, v("amount") / 100f, v("radius"))
            FilterKind.AddNoise -> noise(src, v("amount"), v("mono") >= 0.5f)
            FilterKind.ReduceNoise -> reduceNoise(src, v("strength"))
            FilterKind.Mosaic -> mosaic(src, v("cell").roundToInt())
            FilterKind.Emboss -> emboss(src, v("height").roundToInt(), v("amount") / 100f)
            FilterKind.FindEdges -> findEdges(src)
            FilterKind.DiffuseGlow -> diffuseGlow(src, v("glow") / 100f, v("radius"))
            FilterKind.Oil -> oil(src, v("radius").roundToInt())
            FilterKind.Vignette -> vignette(src, v("amount") / 100f, v("size") / 100f)
        }
    }

    // ---------- helpers on premultiplied channels ----------

    private class Planes(val w: Int, val h: Int, val a: IntArray, val r: IntArray, val g: IntArray, val b: IntArray)

    private fun planes(src: Bitmap): Planes {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val a = IntArray(px.size); val r = IntArray(px.size); val g = IntArray(px.size); val b = IntArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            val al = c ushr 24
            a[i] = al
            r[i] = ((c shr 16) and 0xFF) * al / 255
            g[i] = ((c shr 8) and 0xFF) * al / 255
            b[i] = (c and 0xFF) * al / 255
        }
        return Planes(w, h, a, r, g, b)
    }

    private fun toBitmap(p: Planes): Bitmap {
        val px = IntArray(p.w * p.h)
        for (i in px.indices) {
            val al = p.a[i].coerceIn(0, 255)
            if (al == 0) { px[i] = 0; continue }
            val r = (p.r[i] * 255 / al).coerceIn(0, 255)
            val g = (p.g[i] * 255 / al).coerceIn(0, 255)
            val b = (p.b[i] * 255 / al).coerceIn(0, 255)
            px[i] = (al shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, p.w, p.h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** One box-blur pass along rows then columns. */
    private fun boxPass(ch: IntArray, w: Int, h: Int, r: Int) {
        if (r < 1) return
        val tmp = IntArray(max(w, h))
        val win = 2 * r + 1
        for (y in 0 until h) {
            val o = y * w
            var sum = 0
            for (k in -r..r) sum += ch[o + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[x] = sum / win
                sum += ch[o + (x + r + 1).coerceAtMost(w - 1)] - ch[o + (x - r).coerceAtLeast(0)]
            }
            System.arraycopy(tmp, 0, ch, o, w)
        }
        for (x in 0 until w) {
            var sum = 0
            for (k in -r..r) sum += ch[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                tmp[y] = sum / win
                sum += ch[(y + r + 1).coerceAtMost(h - 1) * w + x] - ch[(y - r).coerceAtLeast(0) * w + x]
            }
            for (y in 0 until h) ch[y * w + x] = tmp[y]
        }
    }

    fun gaussian(src: Bitmap, radius: Float): Bitmap {
        val p = planes(src)
        // Three box passes ≈ gaussian.
        val r = max(1, (radius / 1.7f).roundToInt())
        for (ch in listOf(p.a, p.r, p.g, p.b)) repeat(3) { boxPass(ch, p.w, p.h, r) }
        return toBitmap(p)
    }

    private fun smear(src: Bitmap, steps: Int, transform: (Int, Matrix) -> Unit): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in 1..steps) {
            val m = Matrix()
            transform(i, m)
            // Running average: each new copy gets weight 1/(i+1).
            paint.alpha = (255f / (i + 1)).roundToInt().coerceIn(1, 255)
            c.drawBitmap(src, m, paint)
        }
        return out
    }

    fun motionBlur(src: Bitmap, angle: Float, distance: Float): Bitmap {
        val steps = (distance / 2f).roundToInt().coerceIn(2, 48)
        val rad = Math.toRadians(angle.toDouble())
        val dx = cos(rad).toFloat() * distance; val dy = -sin(rad).toFloat() * distance
        return smear(src, steps) { i, m ->
            val t = i.toFloat() / steps - 0.5f
            m.setTranslate(dx * t, dy * t)
        }
    }

    fun zoomBlur(src: Bitmap, amount: Float): Bitmap {
        val steps = (amount).roundToInt().coerceIn(3, 40)
        val cx = src.width / 2f; val cy = src.height / 2f
        return smear(src, steps) { i, m ->
            val s = 1f + amount / 100f * i / steps
            m.setScale(s, s, cx, cy)
        }
    }

    fun unsharp(src: Bitmap, amount: Float, radius: Float): Bitmap {
        val soft = gaussian(src, radius)
        val w = src.width; val h = src.height
        val a = IntArray(w * h); val b = IntArray(w * h)
        src.getPixels(a, 0, w, 0, 0, w, h)
        soft.getPixels(b, 0, w, 0, 0, w, h)
        soft.recycle()
        for (i in a.indices) {
            val p = a[i]; val q = b[i]
            fun ch(s: Int) = (((p shr s) and 0xFF) + amount * (((p shr s) and 0xFF) - ((q shr s) and 0xFF))).roundToInt().coerceIn(0, 255)
            a[i] = (p and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    fun noise(src: Bitmap, amount: Float, mono: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val rnd = Random(42)
        val k = amount * 2.55f
        for (i in px.indices) {
            val p = px[i]
            if ((p ushr 24) == 0) continue
            val n0 = (rnd.nextFloat() - 0.5f) * 2f * k
            val n1 = if (mono) n0 else (rnd.nextFloat() - 0.5f) * 2f * k
            val n2 = if (mono) n0 else (rnd.nextFloat() - 0.5f) * 2f * k
            val r = (((p shr 16) and 0xFF) + n0).roundToInt().coerceIn(0, 255)
            val g = (((p shr 8) and 0xFF) + n1).roundToInt().coerceIn(0, 255)
            val b = ((p and 0xFF) + n2).roundToInt().coerceIn(0, 255)
            px[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** Edge-preserving smoothing: blur only where neighbours are similar. */
    fun reduceNoise(src: Bitmap, strength: Float): Bitmap {
        val soft = gaussian(src, 1.5f + strength * 0.6f)
        val w = src.width; val h = src.height
        val a = IntArray(w * h); val b = IntArray(w * h)
        src.getPixels(a, 0, w, 0, 0, w, h)
        soft.getPixels(b, 0, w, 0, 0, w, h)
        soft.recycle()
        val limit = 12f + strength * 6f
        for (i in a.indices) {
            val p = a[i]; val q = b[i]
            val d = (abs(((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)) + abs(((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)) + abs((p and 0xFF) - (q and 0xFF))) / 3f
            val t = (1f - d / limit).coerceIn(0f, 1f)
            fun ch(s: Int) = (((p shr s) and 0xFF) + (((q shr s) and 0xFF) - ((p shr s) and 0xFF)) * t).roundToInt()
            a[i] = (p and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    fun mosaic(src: Bitmap, cell: Int): Bitmap {
        val small = Bitmap.createScaledBitmap(src, max(1, src.width / cell), max(1, src.height / cell), true)
        val out = Bitmap.createScaledBitmap(small, src.width, src.height, false)
        small.recycle()
        return if (out.isMutable) out else out.copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun lumOf(c: Int) = 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)

    fun emboss(src: Bitmap, height: Int, amount: Float): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        val d = height.coerceAtLeast(1)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val a = lumOf(px[(y - d).coerceAtLeast(0) * w + (x - d).coerceAtLeast(0)])
            val b = lumOf(px[(y + d).coerceAtMost(h - 1) * w + (x + d).coerceAtMost(w - 1)])
            val v = (128f + (b - a) * amount).roundToInt().coerceIn(0, 255)
            out[i] = (px[i] and 0xFF000000.toInt()) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    fun findEdges(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        fun at(x: Int, y: Int, s: Int) = (px[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)] shr s) and 0xFF
        for (y in 0 until h) for (x in 0 until w) {
            var c = px[y * w + x] and 0xFF000000.toInt()
            for (s in intArrayOf(16, 8, 0)) {
                val gx = -at(x - 1, y - 1, s) - 2 * at(x - 1, y, s) - at(x - 1, y + 1, s) + at(x + 1, y - 1, s) + 2 * at(x + 1, y, s) + at(x + 1, y + 1, s)
                val gy = -at(x - 1, y - 1, s) - 2 * at(x, y - 1, s) - at(x + 1, y - 1, s) + at(x - 1, y + 1, s) + 2 * at(x, y + 1, s) + at(x + 1, y + 1, s)
                val m = (255 - sqrt((gx * gx + gy * gy).toFloat()) / 2f).roundToInt().coerceIn(0, 255)
                c = c or (m shl s)
            }
            out[y * w + x] = c
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    fun diffuseGlow(src: Bitmap, glow: Float, radius: Float): Bitmap {
        val soft = gaussian(src, radius)
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(soft, 0f, 0f, Paint().apply {
            blendMode = BlendMode.SCREEN
            alpha = (glow * 255).roundToInt().coerceIn(0, 255)
        })
        soft.recycle()
        return out
    }

    /** Painterly look: each pixel takes the most common color bucket around it. */
    fun oil(src: Bitmap, radius: Int): Bitmap {
        // Work at half size for speed, then scale back up.
        val sw = max(1, src.width / 2); val sh = max(1, src.height / 2)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        small.recycle()
        val out = IntArray(sw * sh)
        val levels = 20
        val count = IntArray(levels); val sr = IntArray(levels); val sg = IntArray(levels); val sb = IntArray(levels)
        for (y in 0 until sh) for (x in 0 until sw) {
            count.fill(0); sr.fill(0); sg.fill(0); sb.fill(0)
            for (dy in -radius..radius) for (dx in -radius..radius) {
                val c = px[(y + dy).coerceIn(0, sh - 1) * sw + (x + dx).coerceIn(0, sw - 1)]
                val k = (lumOf(c) * (levels - 1) / 255f).roundToInt()
                count[k]++; sr[k] += (c shr 16) and 0xFF; sg[k] += (c shr 8) and 0xFF; sb[k] += c and 0xFF
            }
            var best = 0
            for (k in 1 until levels) if (count[k] > count[best]) best = k
            val n = count[best].coerceAtLeast(1)
            out[y * sw + x] = (px[y * sw + x] and 0xFF000000.toInt()) or ((sr[best] / n) shl 16) or ((sg[best] / n) shl 8) or (sb[best] / n)
        }
        val mid = Bitmap.createBitmap(out, sw, sh, Bitmap.Config.ARGB_8888)
        val big = Bitmap.createScaledBitmap(mid, src.width, src.height, true)
        mid.recycle()
        return if (big.isMutable) big else big.copy(Bitmap.Config.ARGB_8888, true)
    }

    fun vignette(src: Bitmap, amount: Float, size: Float): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val r = sqrt(w * w + h * h) / 2f
        val shader = android.graphics.RadialGradient(
            w / 2f, h / 2f, r,
            intArrayOf(0, 0, android.graphics.Color.argb((amount * 255).roundToInt().coerceIn(0, 255), 0, 0, 0)),
            floatArrayOf(0f, size.coerceIn(0.05f, 0.95f), 1f), android.graphics.Shader.TileMode.CLAMP,
        )
        val p = Paint().apply { this.shader = shader; xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP) }
        Canvas(out).drawRect(0f, 0f, w, h, p)
        return out
    }
}
