package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** Ready-made layouts. Every piece is its own layer, and every text is editable. */
enum class Template(val label: String, val w: Int, val h: Int, val c1: Long, val c2: Long) {
    YouTube("YouTube Thumbnail", 1280, 720, 0xFF0B1F4D, 0xFFFF5910),
    GameDay("Game Day Post", 1080, 1080, 0xFF002D72, 0xFFFF5910),
    Story("Instagram Story", 1080, 1920, 0xFF7B2CBF, 0xFFFF70A6),
    Quote("Quote Post", 1080, 1350, 0xFFF4EDE4, 0xFFE8D5C0),
    Flyer("Event Flyer", 1275, 1650, 0xFF111827, 0xFFFFB703),
    Sale("Sale Post", 1080, 1350, 0xFFE63946, 0xFFFFB703);

    fun build(): EditorState {
        val b = Builder(w, h)
        when (this) {
            YouTube -> {
                b.gradient("Background", c1, 0xFF1E3A8A, diagonal = true)
                b.placeholder("Photo (tap Place)", RectF(w * 0.52f, h * 0.08f, w * 0.97f, h * 0.92f))
                b.shape("Badge", RectF(40f, 40f, 260f, 120f), 0xFFE63946, round = true)
                b.text(TextSpec("LIVE", FontChoice.Black, 56f, Color.WHITE, x = 150f, y = 82f))
                b.text(
                    TextSpec(
                        "YOUR BIG\nTITLE HERE", FontChoice.Black, 128f, 0xFFFFE066.toInt(),
                        strokeWidth = 10f, strokeColor = Color.BLACK, shadow = true, align = 0,
                        x = w * 0.29f, y = h * 0.55f,
                    )
                )
            }
            GameDay -> {
                b.solid("Background", c1)
                b.shape("Stripe", RectF(0f, h * 0.62f, w.toFloat(), h * 0.70f), c2)
                b.text(TextSpec("GAME DAY", FontChoice.Black, 190f, Color.WHITE, strokeWidth = 0f, shadow = true, x = w / 2f, y = h * 0.33f))
                b.text(TextSpec("vs OPPONENT", FontChoice.Condensed, 84f, c2.toInt(), x = w / 2f, y = h * 0.50f))
                b.text(TextSpec("7:10 PM  •  STADIUM", FontChoice.SansBold, 54f, Color.WHITE, x = w / 2f, y = h * 0.82f))
            }
            Story -> {
                b.gradient("Background", c1, c2, diagonal = false)
                b.placeholder("Photo (tap Place)", RectF(w * 0.08f, h * 0.22f, w * 0.92f, h * 0.72f))
                b.text(TextSpec("NEW POST", FontChoice.Black, 130f, Color.WHITE, shadow = true, x = w / 2f, y = h * 0.12f))
                b.text(TextSpec("Tap to see more", FontChoice.Sans, 60f, Color.WHITE, x = w / 2f, y = h * 0.84f))
            }
            Quote -> {
                b.gradient("Background", c1, c2, diagonal = true)
                b.text(TextSpec("“", FontChoice.Serif, 360f, 0xFFB08968.toInt(), x = w * 0.18f, y = h * 0.2f))
                b.text(
                    TextSpec(
                        "Write your quote\nright here, and make\nit something worth\nsharing.",
                        FontChoice.SerifBold, 76f, 0xFF3D2C22.toInt(), x = w / 2f, y = h * 0.48f,
                    )
                )
                b.text(TextSpec("— Your Name", FontChoice.Serif, 54f, 0xFF7F5539.toInt(), x = w / 2f, y = h * 0.78f))
            }
            Flyer -> {
                b.solid("Background", c1)
                b.shape("Header", RectF(0f, 0f, w.toFloat(), h * 0.16f), c2)
                b.text(TextSpec("YOU'RE INVITED", FontChoice.Black, 92f, c1.toInt(), x = w / 2f, y = h * 0.08f))
                b.placeholder("Photo (tap Place)", RectF(w * 0.1f, h * 0.22f, w * 0.9f, h * 0.58f))
                b.text(TextSpec("EVENT NAME", FontChoice.Black, 130f, Color.WHITE, x = w / 2f, y = h * 0.67f))
                b.text(TextSpec("Saturday • 8 PM\n123 Main Street", FontChoice.Sans, 64f, 0xFFD1D5DB.toInt(), x = w / 2f, y = h * 0.8f))
                b.shape("Footer", RectF(0f, h * 0.93f, w.toFloat(), h.toFloat()), c2)
            }
            Sale -> {
                b.solid("Background", c1)
                b.shape("Circle", RectF(w * 0.15f, h * 0.12f, w * 0.85f, h * 0.65f), c2, oval = true)
                b.text(TextSpec("SALE", FontChoice.Black, 230f, c1.toInt(), x = w / 2f, y = h * 0.34f))
                b.text(TextSpec("50% OFF", FontChoice.Black, 120f, Color.WHITE, x = w / 2f, y = h * 0.52f, strokeWidth = 6f, strokeColor = c1.toInt()))
                b.text(TextSpec("THIS WEEKEND ONLY", FontChoice.Condensed, 72f, Color.WHITE, x = w / 2f, y = h * 0.80f))
            }
        }
        return b.state()
    }

    private class Builder(val w: Int, val h: Int) {
        val layers = mutableListOf<Layer>()
        var id = 1L

        fun bmp() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        fun solid(name: String, color: Long) {
            layers += Layer(id++, name, bmp().apply { eraseColor(color.toInt()) })
        }

        fun gradient(name: String, a: Long, b: Long, diagonal: Boolean) {
            val bm = bmp()
            val p = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, if (diagonal) w.toFloat() else 0f, h.toFloat(),
                    a.toInt(), b.toInt(), Shader.TileMode.CLAMP,
                )
            }
            Canvas(bm).drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            layers += Layer(id++, name, bm)
        }

        fun shape(name: String, r: RectF, color: Long, round: Boolean = false, oval: Boolean = false) {
            val bm = bmp()
            val c = Canvas(bm)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }
            when {
                oval -> c.drawOval(r, p)
                round -> c.drawRoundRect(r, r.height() * 0.25f, r.height() * 0.25f, p)
                else -> c.drawRect(r, p)
            }
            layers += Layer(id++, name, bm)
        }

        fun placeholder(name: String, r: RectF) {
            val bm = bmp()
            val c = Canvas(bm)
            c.drawRoundRect(r, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 255, 255, 255) })
            c.drawRoundRect(r, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f
                color = Color.argb(200, 255, 255, 255)
                pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
            })
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = minOf(r.width(), r.height()) * 0.09f
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            c.drawText("+ PHOTO", r.centerX(), r.centerY() + tp.textSize / 3f, tp)
            layers += Layer(id++, name, bm)
        }

        fun text(spec: TextSpec) {
            val name = spec.text.lineSequence().first().take(24).ifBlank { "Text" }
            layers += Layer(id++, name, TextRenderer.render(spec, w, h), text = spec)
        }

        fun state(): EditorState = EditorState(w, h, layers.toList(), layers.last().id).also { it.tool = Tool.Move }
    }
}
