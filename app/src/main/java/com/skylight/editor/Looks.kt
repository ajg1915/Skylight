package com.skylight.editor

import android.graphics.ColorMatrix

/** Settings for the Adjustments panel. All map onto one color matrix. */
data class Adjust(
    val brightness: Float = 0f,   // -100..100
    val contrast: Float = 0f,     // -100..100
    val exposure: Float = 0f,     // -2..2 stops
    val saturation: Float = 0f,   // -100..100
    val hue: Float = 0f,          // -180..180 degrees
    val warmth: Float = 0f,       // -100..100 (blue <-> orange)
    val tint: Float = 0f,         // -100..100 (green <-> magenta)
    val black: Float = 0f,        // levels: 0..100 input black point
    val white: Float = 255f,      // levels: 155..255 input white point
    val red: Float = 0f,          // color balance -100..100
    val green: Float = 0f,
    val blue: Float = 0f,
) {
    val isIdentity: Boolean get() = this == Adjust()

    fun matrix(): ColorMatrix {
        val m = ColorMatrix()

        // Levels: map [black, white] to [0, 255]
        if (black != 0f || white != 255f) {
            val range = (white - black).coerceAtLeast(1f)
            val s = 255f / range
            val o = -black * s
            m.postConcat(ColorMatrix(floatArrayOf(
                s, 0f, 0f, 0f, o,
                0f, s, 0f, 0f, o,
                0f, 0f, s, 0f, o,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        // Exposure (stops)
        if (exposure != 0f) {
            val e = Math.pow(2.0, exposure.toDouble()).toFloat()
            m.postConcat(scale(e, e, e))
        }

        // Brightness & contrast
        if (brightness != 0f || contrast != 0f) {
            val c = 1f + contrast / 100f * (if (contrast > 0) 1.5f else 0.9f)
            val b = brightness * 1.28f
            val t = 128f * (1f - c) + b
            m.postConcat(ColorMatrix(floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f,
            )))
        }

        // Hue
        if (hue != 0f) m.postConcat(hueMatrix(hue))

        // Saturation
        if (saturation != 0f) {
            m.postConcat(ColorMatrix().apply { setSaturation(1f + saturation / 100f) })
        }

        // Warmth & tint & color balance as channel offsets
        val r = warmth * 0.35f + tint * 0.15f + red * 0.6f
        val g = -tint * 0.3f + green * 0.6f
        val bl = -warmth * 0.35f + tint * 0.15f + blue * 0.6f
        if (r != 0f || g != 0f || bl != 0f) {
            m.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, r,
                0f, 1f, 0f, 0f, g,
                0f, 0f, 1f, 0f, bl,
                0f, 0f, 0f, 1f, 0f,
            )))
        }
        return m
    }

    companion object {
        fun scale(r: Float, g: Float, b: Float) = ColorMatrix(floatArrayOf(
            r, 0f, 0f, 0f, 0f,
            0f, g, 0f, 0f, 0f,
            0f, 0f, b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))

        fun hueMatrix(degrees: Float): ColorMatrix {
            val rad = Math.toRadians(degrees.toDouble())
            val cos = Math.cos(rad).toFloat()
            val sin = Math.sin(rad).toFloat()
            val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
            return ColorMatrix(floatArrayOf(
                lr + cos * (1 - lr) + sin * (-lr), lg + cos * (-lg) + sin * (-lg), lb + cos * (-lb) + sin * (1 - lb), 0f, 0f,
                lr + cos * (-lr) + sin * 0.143f, lg + cos * (1 - lg) + sin * 0.140f, lb + cos * (-lb) + sin * -0.283f, 0f, 0f,
                lr + cos * (-lr) + sin * (-(1 - lr)), lg + cos * (-lg) + sin * lg, lb + cos * (1 - lb) + sin * lb, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ))
        }
    }
}

/** One-tap color looks. */
enum class Look(val label: String) {
    Original("Original"),
    Vivid("Vivid"),
    Cinematic("Cinematic"),
    Vintage("Vintage"),
    Warm("Warm"),
    Cool("Cool"),
    Fade("Fade"),
    Mono("B&W"),
    Noir("Noir"),
    Sepia("Sepia"),
    Dramatic("Dramatic"),
    Sunset("Sunset"),
    Ocean("Ocean"),
    Neon("Neon"),
    Matte("Matte"),
    Invert("Invert");

    fun matrix(): ColorMatrix = when (this) {
        Original -> ColorMatrix()
        Vivid -> Adjust(saturation = 45f, contrast = 12f).matrix()
        Cinematic -> ColorMatrix(floatArrayOf(
            1.10f, 0.05f, -0.05f, 0f, 6f,
            0.00f, 1.00f, 0.05f, 0f, 0f,
            0.05f, 0.10f, 0.95f, 0f, 14f,
            0f, 0f, 0f, 1f, 0f,
        )).apply { postConcat(Adjust(contrast = 18f, saturation = -10f).matrix()) }
        Vintage -> ColorMatrix(floatArrayOf(
            0.90f, 0.10f, 0.05f, 0f, 20f,
            0.05f, 0.85f, 0.05f, 0f, 14f,
            0.05f, 0.10f, 0.70f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f,
        )).apply { postConcat(Adjust(contrast = -12f, saturation = -20f).matrix()) }
        Warm -> Adjust(warmth = 45f, saturation = 8f).matrix()
        Cool -> Adjust(warmth = -45f).matrix()
        Fade -> Adjust(contrast = -30f, brightness = 12f, saturation = -25f).matrix()
        Mono -> ColorMatrix().apply { setSaturation(0f) }
        Noir -> ColorMatrix().apply { setSaturation(0f); postConcat(Adjust(contrast = 55f).matrix()) }
        Sepia -> ColorMatrix(floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
        Dramatic -> Adjust(contrast = 45f, saturation = -18f, brightness = -8f).matrix()
        Sunset -> Adjust(warmth = 60f, tint = 25f, saturation = 15f).matrix()
        Ocean -> Adjust(warmth = -35f, tint = -15f, saturation = 15f, hue = -8f).matrix()
        Neon -> Adjust(saturation = 80f, contrast = 25f, hue = 15f).matrix()
        Matte -> Adjust(black = 0f, contrast = -20f, saturation = -12f).matrix().apply {
            // lift blacks
            postConcat(ColorMatrix(floatArrayOf(
                0.88f, 0f, 0f, 0f, 24f,
                0f, 0.88f, 0f, 0f, 24f,
                0f, 0f, 0.88f, 0f, 26f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }
        Invert -> ColorMatrix(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ))
    }
}
