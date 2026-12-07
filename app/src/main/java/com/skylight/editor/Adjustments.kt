package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Photoshop's adjustment types. [lut] ones are per-pixel; the rest are color matrices. */
enum class AdjKind(val label: String, val lut: Boolean) {
    BrightnessContrast("Brightness/Contrast", false),
    Levels("Levels", true),
    Curves("Curves", true),
    Exposure("Exposure", false),
    Vibrance("Vibrance", true),
    HueSaturation("Hue/Saturation", false),
    ColorBalance("Color Balance", false),
    BlackWhite("Black & White", false),
    PhotoFilter("Photo Filter", false),
    ChannelMixer("Channel Mixer", false),
    Invert("Invert", false),
    Posterize("Posterize", true),
    Threshold("Threshold", true),
    GradientMap("Gradient Map", true),
    SelectiveColor("Selective Color", true),
}

/** One slider of an adjustment. */
data class AdjParam(val key: String, val label: String, val min: Float, val max: Float, val default: Float, val decimals: Int = 0)

enum class ColorRange(val label: String, val hue: Float) {
    Reds("Reds", 0f), Yellows("Yellows", 60f), Greens("Greens", 120f),
    Cyans("Cyans", 180f), Blues("Blues", 240f), Magentas("Magentas", 300f),
}

/**
 * Settings of an adjustment layer. Sliders live in [p]; Curves keeps [points]
 * (input→output, 0..255); Gradient Map / Photo Filter keep [colors];
 * Selective Color keeps [range].
 */
data class AdjSpec(
    val kind: AdjKind,
    val p: Map<String, Float> = kind.params().associate { it.key to it.default },
    val points: List<Pair<Float, Float>> = listOf(0f to 0f, 255f to 255f),
    val colors: List<Int> = when (kind) {
        AdjKind.PhotoFilter -> listOf(0xFFEC8A00.toInt())
        AdjKind.GradientMap -> listOf(Color.BLACK, Color.WHITE)
        else -> emptyList()
    },
    val range: ColorRange = ColorRange.Reds,
) {
    operator fun get(key: String): Float = p[key] ?: kind.params().firstOrNull { it.key == key }?.default ?: 0f
    fun with(key: String, v: Float) = copy(p = p + (key to v))

    fun matrix(): ColorMatrix = when (kind) {
        AdjKind.BrightnessContrast -> Adjust(brightness = this["brightness"], contrast = this["contrast"]).matrix()
        AdjKind.Exposure -> Adjust(exposure = this["exposure"]).matrix().apply {
            val o = this@AdjSpec["offset"] * 255f
            postConcat(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, o, 0f, 1f, 0f, 0f, o, 0f, 0f, 1f, 0f, o, 0f, 0f, 0f, 1f, 0f)))
        }
        AdjKind.HueSaturation -> ColorMatrix().apply {
            postConcat(Adjust.hueMatrix(this@AdjSpec["hue"]))
            postConcat(ColorMatrix().apply { setSaturation(1f + this@AdjSpec["saturation"] / 100f) })
            val l = this@AdjSpec["lightness"]
            if (l != 0f) {
                // Photoshop-like: positive blends toward white, negative toward black.
                val k = abs(l) / 100f
                val s = 1f - k
                val o = if (l > 0) 255f * k else 0f
                postConcat(ColorMatrix(floatArrayOf(s, 0f, 0f, 0f, o, 0f, s, 0f, 0f, o, 0f, 0f, s, 0f, o, 0f, 0f, 0f, 1f, 0f)))
            }
        }
        AdjKind.ColorBalance -> Adjust(red = this["cyanRed"], green = this["magentaGreen"], blue = this["yellowBlue"]).matrix()
        AdjKind.BlackWhite -> {
            val r = this["reds"] / 100f; val g = this["greens"] / 100f; val b = this["blues"] / 100f
            ColorMatrix(floatArrayOf(r, g, b, 0f, 0f, r, g, b, 0f, 0f, r, g, b, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        }
        AdjKind.PhotoFilter -> {
            val c = colors.firstOrNull() ?: 0xFFEC8A00.toInt()
            val d = this["density"] / 100f
            Adjust.scale(
                1f - d + d * Color.red(c) / 255f,
                1f - d + d * Color.green(c) / 255f,
                1f - d + d * Color.blue(c) / 255f,
            ).apply {
                // keep overall brightness roughly the same
                val lum = (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255f
                val comp = 1f / (1f - d + d * lum).coerceAtLeast(0.2f)
                postConcat(Adjust.scale(comp, comp, comp))
            }
        }
        AdjKind.ChannelMixer -> ColorMatrix(floatArrayOf(
            this["rr"] / 100f, this["rg"] / 100f, this["rb"] / 100f, 0f, 0f,
            this["gr"] / 100f, this["gg"] / 100f, this["gb"] / 100f, 0f, 0f,
            this["br"] / 100f, this["bg"] / 100f, this["bb"] / 100f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
        AdjKind.Invert -> ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
        else -> ColorMatrix()
    }

    /** Per-pixel version for the [AdjKind.lut] kinds (also works for matrix kinds). */
    fun apply(src: Bitmap): Bitmap {
        if (!kind.lut) return ImageOps.applyMatrix(src, matrix())
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        when (kind) {
            AdjKind.Levels, AdjKind.Curves, AdjKind.Posterize -> {
                val lut = buildLut()
                for (i in px.indices) {
                    val c = px[i]
                    px[i] = (c and 0xFF000000.toInt()) or (lut[(c shr 16) and 0xFF] shl 16) or (lut[(c shr 8) and 0xFF] shl 8) or lut[c and 0xFF]
                }
            }
            AdjKind.Threshold -> {
                val t = this["level"]
                for (i in px.indices) {
                    val c = px[i]
                    val l = 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
                    px[i] = (c and 0xFF000000.toInt()) or (if (l >= t) 0xFFFFFF else 0)
                }
            }
            AdjKind.GradientMap -> {
                val stops = colors.ifEmpty { listOf(Color.BLACK, Color.WHITE) }
                val map = IntArray(256) { v -> gradientAt(stops, v / 255f) }
                for (i in px.indices) {
                    val c = px[i]
                    val l = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)).roundToInt().coerceIn(0, 255)
                    px[i] = (c and 0xFF000000.toInt()) or (map[l] and 0xFFFFFF)
                }
            }
            AdjKind.Vibrance -> {
                val vib = this["vibrance"] / 100f
                val sat = this["saturation"] / 100f
                for (i in px.indices) {
                    val c = px[i]
                    var r = ((c shr 16) and 0xFF).toFloat(); var g = ((c shr 8) and 0xFF).toFloat(); var b = (c and 0xFF).toFloat()
                    val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
                    val curSat = if (mx == 0f) 0f else (mx - mn) / mx
                    // Vibrance boosts dull colors more than already-strong ones.
                    val amt = 1f + sat + vib * (1f - curSat)
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    r = l + (r - l) * amt; g = l + (g - l) * amt; b = l + (b - l) * amt
                    px[i] = (c and 0xFF000000.toInt()) or (cl(r) shl 16) or (cl(g) shl 8) or cl(b)
                }
            }
            AdjKind.SelectiveColor -> {
                val cy = this["cyan"] / 100f; val mg = this["magenta"] / 100f
                val ye = this["yellow"] / 100f; val bk = this["black"] / 100f
                val hsv = FloatArray(3)
                for (i in px.indices) {
                    val c = px[i]
                    Color.colorToHSV(c, hsv)
                    var d = abs(hsv[0] - range.hue)
                    if (d > 180f) d = 360f - d
                    val weight = ((1f - d / 60f).coerceIn(0f, 1f)) * hsv[1]
                    if (weight <= 0.001f) continue
                    var r = ((c shr 16) and 0xFF).toFloat(); var g = ((c shr 8) and 0xFF).toFloat(); var b = (c and 0xFF).toFloat()
                    // More cyan = less red, more magenta = less green, more yellow = less blue.
                    r -= cy * 255f * weight; g -= mg * 255f * weight; b -= ye * 255f * weight
                    val k = 1f - bk * weight
                    r *= k; g *= k; b *= k
                    px[i] = (c and 0xFF000000.toInt()) or (cl(r) shl 16) or (cl(g) shl 8) or cl(b)
                }
            }
            else -> Unit
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun cl(v: Float) = v.roundToInt().coerceIn(0, 255)

    fun buildLut(): IntArray = when (kind) {
        AdjKind.Levels -> {
            val ib = this["inBlack"]; val iw = this["inWhite"].coerceAtLeast(ib + 1f)
            val gamma = this["gamma"].coerceAtLeast(0.05f)
            val ob = this["outBlack"]; val ow = this["outWhite"]
            IntArray(256) { v ->
                val t = ((v - ib) / (iw - ib)).coerceIn(0f, 1f).pow(1f / gamma)
                cl(ob + t * (ow - ob))
            }
        }
        AdjKind.Curves -> curveLut(points)
        AdjKind.Posterize -> {
            val n = this["levels"].roundToInt().coerceIn(2, 64)
            IntArray(256) { v -> cl((v / 255f * (n - 1)).roundToInt() * 255f / (n - 1)) }
        }
        else -> IntArray(256) { it }
    }

    companion object {
        /** Smooth curve through the points (monotone cubic), as a 256-entry table. */
        fun curveLut(pts: List<Pair<Float, Float>>): IntArray {
            val p = pts.sortedBy { it.first }.distinctBy { it.first.roundToInt() }
            if (p.size < 2) return IntArray(256) { it }
            val n = p.size
            val xs = FloatArray(n) { p[it].first }
            val ys = FloatArray(n) { p[it].second }
            val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / (xs[it + 1] - xs[it]).coerceAtLeast(0.001f) }
            val m = FloatArray(n)
            m[0] = d[0]; m[n - 1] = d[n - 2]
            for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) / 2f
            for (i in 0 until n - 1) {
                if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
                val a = m[i] / d[i]; val b = m[i + 1] / d[i]
                val s = a * a + b * b
                if (s > 9f) { val t = 3f / kotlin.math.sqrt(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
            }
            return IntArray(256) { v ->
                val x = v.toFloat()
                when {
                    x <= xs[0] -> ys[0].roundToInt()
                    x >= xs[n - 1] -> ys[n - 1].roundToInt()
                    else -> {
                        var k = 0
                        while (k < n - 2 && x > xs[k + 1]) k++
                        val hh = xs[k + 1] - xs[k]
                        val t = (x - xs[k]) / hh
                        val t2 = t * t; val t3 = t2 * t
                        val y = (2 * t3 - 3 * t2 + 1) * ys[k] + (t3 - 2 * t2 + t) * hh * m[k] +
                            (-2 * t3 + 3 * t2) * ys[k + 1] + (t3 - t2) * hh * m[k + 1]
                        y.roundToInt()
                    }
                }.coerceIn(0, 255)
            }
        }

        fun gradientAt(stops: List<Int>, t: Float): Int {
            if (stops.size == 1) return stops[0]
            val f = t.coerceIn(0f, 1f) * (stops.size - 1)
            val i = f.toInt().coerceAtMost(stops.size - 2)
            val u = f - i
            val a = stops[i]; val b = stops[i + 1]
            fun mix(x: Int, y: Int) = (x + (y - x) * u).roundToInt().coerceIn(0, 255)
            return Color.rgb(mix(Color.red(a), Color.red(b)), mix(Color.green(a), Color.green(b)), mix(Color.blue(a), Color.blue(b)))
        }
    }
}

fun AdjKind.params(): List<AdjParam> = when (this) {
    AdjKind.BrightnessContrast -> listOf(
        AdjParam("brightness", "Brightness", -100f, 100f, 0f),
        AdjParam("contrast", "Contrast", -100f, 100f, 0f),
    )
    AdjKind.Levels -> listOf(
        AdjParam("inBlack", "Input black", 0f, 253f, 0f),
        AdjParam("gamma", "Midtones", 0.1f, 3f, 1f, 2),
        AdjParam("inWhite", "Input white", 2f, 255f, 255f),
        AdjParam("outBlack", "Output black", 0f, 255f, 0f),
        AdjParam("outWhite", "Output white", 0f, 255f, 255f),
    )
    AdjKind.Curves -> emptyList()
    AdjKind.Exposure -> listOf(
        AdjParam("exposure", "Exposure", -3f, 3f, 0f, 2),
        AdjParam("offset", "Offset", -0.5f, 0.5f, 0f, 2),
    )
    AdjKind.Vibrance -> listOf(
        AdjParam("vibrance", "Vibrance", -100f, 100f, 0f),
        AdjParam("saturation", "Saturation", -100f, 100f, 0f),
    )
    AdjKind.HueSaturation -> listOf(
        AdjParam("hue", "Hue", -180f, 180f, 0f),
        AdjParam("saturation", "Saturation", -100f, 100f, 0f),
        AdjParam("lightness", "Lightness", -100f, 100f, 0f),
    )
    AdjKind.ColorBalance -> listOf(
        AdjParam("cyanRed", "Cyan ↔ Red", -100f, 100f, 0f),
        AdjParam("magentaGreen", "Magenta ↔ Green", -100f, 100f, 0f),
        AdjParam("yellowBlue", "Yellow ↔ Blue", -100f, 100f, 0f),
    )
    AdjKind.BlackWhite -> listOf(
        AdjParam("reds", "Reds", -100f, 200f, 30f),
        AdjParam("greens", "Greens", -100f, 200f, 59f),
        AdjParam("blues", "Blues", -100f, 200f, 11f),
    )
    AdjKind.PhotoFilter -> listOf(AdjParam("density", "Density", 0f, 100f, 25f))
    AdjKind.ChannelMixer -> listOf(
        AdjParam("rr", "Red ← Red", -200f, 200f, 100f), AdjParam("rg", "Red ← Green", -200f, 200f, 0f), AdjParam("rb", "Red ← Blue", -200f, 200f, 0f),
        AdjParam("gr", "Green ← Red", -200f, 200f, 0f), AdjParam("gg", "Green ← Green", -200f, 200f, 100f), AdjParam("gb", "Green ← Blue", -200f, 200f, 0f),
        AdjParam("br", "Blue ← Red", -200f, 200f, 0f), AdjParam("bg", "Blue ← Green", -200f, 200f, 0f), AdjParam("bb", "Blue ← Blue", -200f, 200f, 100f),
    )
    AdjKind.Invert -> emptyList()
    AdjKind.Posterize -> listOf(AdjParam("levels", "Levels", 2f, 32f, 4f))
    AdjKind.Threshold -> listOf(AdjParam("level", "Threshold level", 1f, 255f, 128f))
    AdjKind.GradientMap -> emptyList()
    AdjKind.SelectiveColor -> listOf(
        AdjParam("cyan", "Cyan", -100f, 100f, 0f),
        AdjParam("magenta", "Magenta", -100f, 100f, 0f),
        AdjParam("yellow", "Yellow", -100f, 100f, 0f),
        AdjParam("black", "Black", -100f, 100f, 0f),
    )
}
