package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Built-in overlay graphics, all generated on the phone. */
enum class OverlayKind(val label: String, val blend: Blend, val opacity: Float, val preview: Long) {
    LeakWarm("Light Leak", Blend.Screen, 0.85f, 0xFFFF8A3D),
    LeakPink("Pink Leak", Blend.Screen, 0.8f, 0xFFFF5FA2),
    Flare("Lens Flare", Blend.Screen, 0.9f, 0xFFFFE6A0),
    Bokeh("Bokeh", Blend.Screen, 0.8f, 0xFFFFD27A),
    Grain("Film Grain", Blend.Overlay, 0.55f, 0xFF808080),
    Dust("Dust & Scratches", Blend.Screen, 0.7f, 0xFFDDDDDD),
    Vignette("Vignette", Blend.Multiply, 0.85f, 0xFF222222),
    Sunset("Sunset Glow", Blend.SoftLight, 0.8f, 0xFFFF7A59),
    Rainbow("Rainbow", Blend.Overlay, 0.45f, 0xFF7B61FF),
    Paper("Paper", Blend.Multiply, 0.6f, 0xFFE8DCC4),
    Halftone("Halftone", Blend.Multiply, 0.35f, 0xFF333333),
    Scanlines("VHS Lines", Blend.Multiply, 0.35f, 0xFF444444);

    fun render(w: Int, h: Int, seed: Int = Random.nextInt()): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(seed)
        val minSide = min(w, h).toFloat()
        val maxSide = max(w, h).toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        fun glow(x: Float, y: Float, r: Float, color: Int, alpha: Int = 255) {
            val col = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
            p.shader = RadialGradient(x, y, max(1f, r), col, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
            p.shader = null
        }

        when (this) {
            LeakWarm -> {
                glow(0f, 0f, maxSide * 0.75f, 0xFFFF6A00.toInt(), 230)
                glow(w * 0.1f, h * 0.35f, maxSide * 0.45f, 0xFFFF2D2D.toInt(), 170)
                glow(w * 0.05f, h * 0.05f, minSide * 0.35f, 0xFFFFE08A.toInt(), 255)
                glow(w.toFloat(), h.toFloat(), maxSide * 0.4f, 0xFFFF9A3C.toInt(), 120)
            }
            LeakPink -> {
                glow(w.toFloat(), 0f, maxSide * 0.7f, 0xFFFF3EA5.toInt(), 220)
                glow(w * 0.85f, h * 0.4f, maxSide * 0.45f, 0xFF9B5CFF.toInt(), 160)
                glow(w.toFloat(), h * 0.05f, minSide * 0.3f, 0xFFFFD1E8.toInt(), 255)
            }
            Flare -> {
                val fx = w * 0.72f; val fy = h * 0.25f
                glow(fx, fy, minSide * 0.55f, 0xFFFFC46B.toInt(), 200)
                glow(fx, fy, minSide * 0.12f, Color.WHITE, 255)
                // ghosts along the line through the center
                val cx = w / 2f; val cy = h / 2f
                for (i in 1..5) {
                    val t = i / 3f
                    val gx = fx + (cx - fx) * t * 1.6f
                    val gy = fy + (cy - fy) * t * 1.6f
                    val col = listOf(0xFF7CC6FF, 0xFFB78CFF, 0xFFFFE38A, 0xFF8CFFC1, 0xFFFF9AC8)[i - 1].toInt()
                    glow(gx, gy, minSide * (0.04f + 0.03f * i), col, 140)
                }
                p.style = Paint.Style.STROKE
                p.strokeWidth = minSide * 0.01f
                p.color = Color.argb(60, 255, 210, 150)
                c.drawCircle(fx, fy, minSide * 0.3f, p)
                p.style = Paint.Style.FILL
            }
            Bokeh -> {
                val colors = listOf(0xFFFFD27A, 0xFFFF9F6B, 0xFFFFF1C2, 0xFF9FD8FF, 0xFFFFB3D9).map { it.toInt() }
                repeat(38) {
                    val r = minSide * (0.02f + rnd.nextFloat() * 0.07f)
                    val col = colors[rnd.nextInt(colors.size)]
                    p.color = Color.argb(60 + rnd.nextInt(90), Color.red(col), Color.green(col), Color.blue(col))
                    p.maskFilter = BlurMaskFilter(r * 0.25f, BlurMaskFilter.Blur.NORMAL)
                    c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, r, p)
                }
                p.maskFilter = null
            }
            Grain -> {
                val px = IntArray(w * h)
                for (i in px.indices) {
                    val v = (128 + (rnd.nextFloat() - 0.5f) * 110).toInt().coerceIn(0, 255)
                    px[i] = Color.rgb(v, v, v)
                }
                bmp.setPixels(px, 0, w, 0, 0, w, h)
            }
            Dust -> {
                p.color = Color.WHITE
                repeat((w * h / 9000).coerceIn(80, 900)) {
                    p.alpha = 80 + rnd.nextInt(175)
                    c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 0.6f + rnd.nextFloat() * minSide * 0.003f, p)
                }
                p.style = Paint.Style.STROKE
                repeat(14) {
                    p.alpha = 60 + rnd.nextInt(120)
                    p.strokeWidth = 0.8f + rnd.nextFloat() * 1.6f
                    val x = rnd.nextFloat() * w
                    val y = rnd.nextFloat() * h
                    val len = minSide * (0.05f + rnd.nextFloat() * 0.3f)
                    val ang = rnd.nextFloat() * Math.PI.toFloat()
                    c.drawLine(x, y, x + len * kotlin.math.cos(ang), y + len * kotlin.math.sin(ang), p)
                }
                p.style = Paint.Style.FILL
            }
            Vignette -> {
                val r = hypot(w / 2f, h / 2f)
                p.shader = RadialGradient(
                    w / 2f, h / 2f, r,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(235, 0, 0, 0)),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
                )
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                p.shader = null
            }
            Sunset -> {
                p.shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xFFFFB347.toInt(), 0xFFFF5E62.toInt(), 0xFF6A3093.toInt()),
                    null, Shader.TileMode.CLAMP,
                )
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                p.shader = null
            }
            Rainbow -> {
                val cols = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 0.9f, 1f)) }
                p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), cols, null, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                p.shader = null
            }
            Paper -> {
                // Low-res noise blown up = soft blotches, then fine fibers on top.
                val sw = max(8, w / 24); val sh = max(8, h / 24)
                val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
                val spx = IntArray(sw * sh) {
                    val v = 214 + rnd.nextInt(34)
                    Color.rgb(v, (v * 0.97f).toInt(), (v * 0.9f).toInt())
                }
                small.setPixels(spx, 0, sw, 0, 0, sw, sh)
                val big = Bitmap.createScaledBitmap(small, w, h, true)
                c.drawBitmap(big, 0f, 0f, null)
                small.recycle(); big.recycle()
                p.style = Paint.Style.STROKE
                repeat((w * h / 4000).coerceIn(200, 1500)) {
                    p.color = Color.argb(25 + rnd.nextInt(30), 120, 100, 70)
                    p.strokeWidth = 0.6f
                    val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                    c.drawLine(x, y, x + (rnd.nextFloat() - 0.5f) * 14f, y + (rnd.nextFloat() - 0.5f) * 14f, p)
                }
                p.style = Paint.Style.FILL
            }
            Halftone -> {
                c.drawColor(Color.WHITE)
                p.color = Color.BLACK
                val step = max(10f, minSide / 70f)
                var y = 0f
                var row = 0
                while (y < h + step) {
                    var x = if (row % 2 == 0) 0f else step / 2
                    while (x < w + step) {
                        val t = (x / w + y / h) / 2f
                        c.drawCircle(x, y, step * (0.08f + 0.38f * t), p)
                        x += step
                    }
                    y += step * 0.866f
                    row++
                }
            }
            Scanlines -> {
                c.drawColor(Color.WHITE)
                p.color = Color.BLACK
                val gap = max(3f, h / 360f)
                var y = 0f
                while (y < h) {
                    c.drawRect(0f, y, w.toFloat(), y + gap / 2f, p)
                    y += gap
                }
            }
        }
        return bmp
    }
}
