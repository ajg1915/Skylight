package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** Pixel math behind the retouch tools (blur, sharpen, healing, spot healing). */
object Retouch {

    /** Soft blur: shrink then grow back with filtering, twice for smoothness. */
    fun blur(src: Bitmap, radius: Float): Bitmap {
        val f = max(2f, radius / 2f)
        val w = max(1, (src.width / f).roundToInt())
        val h = max(1, (src.height / f).roundToInt())
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val mid = Bitmap.createScaledBitmap(small, max(1, w * 2), max(1, h * 2), true)
        small.recycle()
        val out = Bitmap.createScaledBitmap(mid, src.width, src.height, true)
        mid.recycle()
        return if (out.isMutable) out else out.copy(Bitmap.Config.ARGB_8888, true)
    }

    /** Unsharp mask. */
    fun sharpen(src: Bitmap, amount: Float = 1.3f): Bitmap {
        val w = src.width
        val h = src.height
        val soft = blur(src, 4f)
        val a = IntArray(w * h)
        val b = IntArray(w * h)
        src.getPixels(a, 0, w, 0, 0, w, h)
        soft.getPixels(b, 0, w, 0, 0, w, h)
        soft.recycle()
        for (i in a.indices) {
            val p = a[i]
            val q = b[i]
            val r = clamp(((p shr 16) and 0xFF) + amount * (((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)))
            val g = clamp(((p shr 8) and 0xFF) + amount * (((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)))
            val bl = clamp((p and 0xFF) + amount * ((p and 0xFF) - (q and 0xFF)))
            a[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun clamp(v: Float): Int = v.roundToInt().coerceIn(0, 255)

    private fun crop(src: Bitmap, r: Rect, dx: Int = 0, dy: Int = 0): Bitmap {
        val out = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, (-(r.left + dx)).toFloat(), (-(r.top + dy)).toFloat(), null)
        return out
    }

    /**
     * Healing brush: keeps the texture of the cloned source but takes the
     * light and color of the destination. [stroke] holds the cloned pixels
     * (with soft alpha) and is rewritten in place.
     */
    fun heal(layer: Bitmap, source: Bitmap, stroke: Bitmap, offX: Int, offY: Int, brush: Float) {
        val bounds = ImageOps.contentBounds(stroke) ?: return
        val pad = (brush * 0.6f).toInt() + 4
        val r = Rect(
            max(0, bounds.left.toInt() - pad), max(0, bounds.top.toInt() - pad),
            min(layer.width, bounds.right.toInt() + pad), min(layer.height, bounds.bottom.toInt() + pad),
        )
        if (r.width() < 2 || r.height() < 2) return
        val d = crop(layer, r)
        val s = crop(source, r, offX, offY)
        val radius = max(4f, brush / 3f)
        val ld = blur(d, radius)
        val ls = blur(s, radius)
        val w = r.width(); val h = r.height()
        val sp = IntArray(w * h); val lsp = IntArray(w * h); val ldp = IntArray(w * h); val st = IntArray(w * h)
        s.getPixels(sp, 0, w, 0, 0, w, h)
        ls.getPixels(lsp, 0, w, 0, 0, w, h)
        ld.getPixels(ldp, 0, w, 0, 0, w, h)
        stroke.getPixels(st, 0, w, r.left, r.top, w, h)
        for (i in sp.indices) {
            val alpha = st[i] ushr 24
            if (alpha == 0) { st[i] = 0; continue }
            val p = sp[i]; val q = lsp[i]; val t = ldp[i]
            val rr = clamp((((p shr 16) and 0xFF) - ((q shr 16) and 0xFF) + ((t shr 16) and 0xFF)).toFloat())
            val gg = clamp((((p shr 8) and 0xFF) - ((q shr 8) and 0xFF) + ((t shr 8) and 0xFF)).toFloat())
            val bb = clamp(((p and 0xFF) - (q and 0xFF) + (t and 0xFF)).toFloat())
            // keep the stroke's alpha so edges stay soft
            st[i] = (alpha shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
        stroke.setPixels(st, 0, w, r.left, r.top, w, h)
        d.recycle(); s.recycle(); ld.recycle(); ls.recycle()
    }

    /**
     * Spot healing: fills the painted area ([mask] alpha) from its
     * surroundings, then adds a little grain so it doesn't look smeared.
     * Returns the new layer bitmap.
     */
    fun spotHeal(layer: Bitmap, mask: Bitmap, brush: Float): Bitmap {
        val out = layer.copy(Bitmap.Config.ARGB_8888, true)
        val bounds = ImageOps.contentBounds(mask) ?: return out
        val pad = (brush * 0.75f).toInt() + 6
        val r = Rect(
            max(0, bounds.left.toInt() - pad), max(0, bounds.top.toInt() - pad),
            min(layer.width, bounds.right.toInt() + pad), min(layer.height, bounds.bottom.toInt() + pad),
        )
        val w = r.width(); val h = r.height()
        if (w < 3 || h < 3) return out
        val px = IntArray(w * h); val mk = IntArray(w * h)
        layer.getPixels(px, 0, w, r.left, r.top, w, h)
        mask.getPixels(mk, 0, w, r.left, r.top, w, h)

        // Channels as floats; unknown = painted pixels.
        val ch = Array(4) { FloatArray(w * h) }
        val known = BooleanArray(w * h)
        for (i in px.indices) {
            val p = px[i]
            ch[0][i] = ((p ushr 24) and 0xFF).toFloat()
            ch[1][i] = ((p shr 16) and 0xFF).toFloat()
            ch[2][i] = ((p shr 8) and 0xFF).toFloat()
            ch[3][i] = (p and 0xFF).toFloat()
            known[i] = (mk[i] ushr 24) < 10
        }
        if (known.none { it }) return out

        val filled = fillPyramid(ch, known, w, h)

        // Grain: match the surrounding texture strength.
        var sum = 0.0; var n = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (!known[i] || !known[i - 1] || !known[i + 1]) continue
            val dv = ch[1][i] - (ch[1][i - 1] + ch[1][i + 1]) / 2f
            sum += dv * dv; n++
        }
        val grain = if (n > 0) sqrt(sum / n).toFloat().coerceAtMost(18f) * 0.7f else 0f
        val rnd = Random(7)

        for (i in px.indices) {
            val m = (mk[i] ushr 24) / 255f
            if (m <= 0f) continue
            val g = if (grain > 0f) (rnd.nextFloat() - 0.5f) * 2f * grain else 0f
            val a = filled[0][i]
            val rr = filled[1][i] + g; val gg = filled[2][i] + g; val bb = filled[3][i] + g
            val p = px[i]
            fun mix(old: Int, new: Float) = clamp(old + (new - old) * m)
            px[i] = (mix((p ushr 24) and 0xFF, a) shl 24) or
                (mix((p shr 16) and 0xFF, rr) shl 16) or
                (mix((p shr 8) and 0xFF, gg) shl 8) or
                mix(p and 0xFF, bb)
        }
        out.setPixels(px, 0, w, r.left, r.top, w, h)
        return out
    }

    /** Multi-scale fill of unknown pixels from known neighbors. */
    private fun fillPyramid(ch: Array<FloatArray>, known: BooleanArray, w: Int, h: Int): Array<FloatArray> {
        if (w <= 24 || h <= 24) {
            val res = Array(4) { ch[it].copyOf() }
            diffuse(res, known, w, h, initFromMean = true, iterations = 400)
            return res
        }
        // Downsample by 2, averaging known pixels only.
        val w2 = (w + 1) / 2; val h2 = (h + 1) / 2
        val sch = Array(4) { FloatArray(w2 * h2) }
        val sk = BooleanArray(w2 * h2)
        for (y in 0 until h2) for (x in 0 until w2) {
            var cnt = 0
            val acc = FloatArray(4)
            for (dy in 0..1) for (dx in 0..1) {
                val xx = x * 2 + dx; val yy = y * 2 + dy
                if (xx >= w || yy >= h) continue
                val i = yy * w + xx
                if (known[i]) { cnt++; for (c in 0..3) acc[c] += ch[c][i] }
            }
            val j = y * w2 + x
            if (cnt > 0) { sk[j] = true; for (c in 0..3) sch[c][j] = acc[c] / cnt }
        }
        val coarse = fillPyramid(sch, sk, w2, h2)
        val res = Array(4) { ch[it].copyOf() }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!known[i]) {
                val j = min(y / 2, h2 - 1) * w2 + min(x / 2, w2 - 1)
                for (c in 0..3) res[c][i] = coarse[c][j]
            }
        }
        diffuse(res, known, w, h, initFromMean = false, iterations = 24)
        return res
    }

    private fun diffuse(ch: Array<FloatArray>, known: BooleanArray, w: Int, h: Int, initFromMean: Boolean, iterations: Int) {
        if (initFromMean) {
            for (c in 0..3) {
                var s = 0.0; var n = 0
                for (i in known.indices) if (known[i]) { s += ch[c][i]; n++ }
                val mean = if (n > 0) (s / n).toFloat() else 128f
                for (i in known.indices) if (!known[i]) ch[c][i] = mean
            }
        }
        val unknown = known.indices.filter { !known[it] }.toIntArray()
        repeat(iterations) {
            for (i in unknown) {
                val x = i % w; val y = i / w
                for (c in 0..3) {
                    var s = 0f; var n = 0
                    if (x > 0) { s += ch[c][i - 1]; n++ }
                    if (x < w - 1) { s += ch[c][i + 1]; n++ }
                    if (y > 0) { s += ch[c][i - w]; n++ }
                    if (y < h - 1) { s += ch[c][i + w]; n++ }
                    ch[c][i] = s / n
                }
            }
        }
    }

    /** Copies a soft round dab from [buf] onto [target] at (cx, cy). */
    fun dab(target: Canvas, buf: Bitmap, tmp: Bitmap, cx: Float, cy: Float, strength: Float, softMask: Paint) {
        tmp.eraseColor(0)
        val c = Canvas(tmp)
        c.drawBitmap(buf, 0f, 0f, null)
        c.drawPaint(softMask)
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (strength * 255).toInt().coerceIn(0, 255) }
        target.drawBitmap(tmp, cx - tmp.width / 2f, cy - tmp.height / 2f, p)
    }
}
