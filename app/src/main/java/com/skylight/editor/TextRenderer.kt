package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil

object TextRenderer {

    private fun paintFor(spec: TextSpec): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(spec.font.family, if (spec.font.bold) Typeface.BOLD else Typeface.NORMAL)
        textSize = spec.size
        color = spec.color
    }

    private fun layoutFor(spec: TextSpec, paint: TextPaint): StaticLayout {
        val text = spec.text.ifEmpty { " " }
        val width = ceil(Layout.getDesiredWidth(text, paint)).toInt().coerceAtLeast(1)
        val align = when (spec.align) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(align)
            .setIncludePad(true)
            .build()
    }

    /** Size of the text block before scale/rotation, including stroke room. */
    fun localSize(spec: TextSpec): Pair<Float, Float> {
        val paint = paintFor(spec)
        val layout = layoutFor(spec, paint)
        val pad = spec.strokeWidth + if (spec.shadow) spec.size * 0.08f else 0f
        return (layout.width + pad * 2) to (layout.height + pad * 2)
    }

    /** The four corners of the text box on the canvas, in order TL, TR, BR, BL. */
    fun corners(spec: TextSpec): List<Pair<Float, Float>> {
        val (w, h) = localSize(spec)
        val m = android.graphics.Matrix().apply {
            postScale(spec.scale, spec.scale)
            postRotate(spec.rotation)
            postTranslate(spec.x, spec.y)
        }
        val pts = floatArrayOf(-w / 2, -h / 2, w / 2, -h / 2, w / 2, h / 2, -w / 2, h / 2)
        m.mapPoints(pts)
        return listOf(pts[0] to pts[1], pts[2] to pts[3], pts[4] to pts[5], pts[6] to pts[7])
    }

    fun bounds(spec: TextSpec): RectF {
        val c = corners(spec)
        return RectF(
            c.minOf { it.first }, c.minOf { it.second },
            c.maxOf { it.first }, c.maxOf { it.second },
        )
    }

    fun render(spec: TextSpec, width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), spec)
        return bmp
    }

    fun draw(canvas: Canvas, spec: TextSpec) {
        val paint = paintFor(spec)
        val layout = layoutFor(spec, paint)
        canvas.save()
        canvas.translate(spec.x, spec.y)
        canvas.rotate(spec.rotation)
        canvas.scale(spec.scale, spec.scale)
        canvas.translate(-layout.width / 2f, -layout.height / 2f)

        if (spec.shadow) {
            paint.setShadowLayer(spec.size * 0.06f, spec.size * 0.03f, spec.size * 0.05f, Color.argb(170, 0, 0, 0))
        }
        if (spec.strokeWidth > 0f) {
            val fillColor = paint.color
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = spec.strokeWidth * 2f // half of it hides under the fill
            paint.color = spec.strokeColor
            layout.draw(canvas)
            paint.clearShadowLayer()
            paint.style = Paint.Style.FILL
            paint.color = fillColor
        }
        layout.draw(canvas)
        canvas.restore()
    }
}
