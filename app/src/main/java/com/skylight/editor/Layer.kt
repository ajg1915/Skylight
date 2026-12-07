package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BlendMode

/** Photoshop-style layer blend modes. */
enum class Blend(val label: String, val mode: BlendMode?) {
    Normal("Normal", null),
    Darken("Darken", BlendMode.DARKEN),
    Multiply("Multiply", BlendMode.MULTIPLY),
    ColorBurn("Color Burn", BlendMode.COLOR_BURN),
    Lighten("Lighten", BlendMode.LIGHTEN),
    Screen("Screen", BlendMode.SCREEN),
    ColorDodge("Color Dodge", BlendMode.COLOR_DODGE),
    Plus("Linear Dodge (Add)", BlendMode.PLUS),
    Overlay("Overlay", BlendMode.OVERLAY),
    SoftLight("Soft Light", BlendMode.SOFT_LIGHT),
    HardLight("Hard Light", BlendMode.HARD_LIGHT),
    Difference("Difference", BlendMode.DIFFERENCE),
    Exclusion("Exclusion", BlendMode.EXCLUSION),
    Hue("Hue", BlendMode.HUE),
    Saturation("Saturation", BlendMode.SATURATION),
    Color("Color", BlendMode.COLOR),
    Luminosity("Luminosity", BlendMode.LUMINOSITY),
}

enum class FontChoice(val label: String, val family: String, val bold: Boolean) {
    Sans("Sans", "sans-serif", false),
    SansBold("Sans Bold", "sans-serif", true),
    Black("Heavy", "sans-serif-black", false),
    Condensed("Condensed", "sans-serif-condensed", true),
    Serif("Serif", "serif", false),
    SerifBold("Serif Bold", "serif", true),
    Mono("Mono", "monospace", false),
    Script("Script", "cursive", false),
    Casual("Casual", "casual", false),
}

/** An editable text layer's settings. Position is the text's center, in canvas pixels. */
data class TextSpec(
    val text: String,
    val font: FontChoice = FontChoice.Black,
    val size: Float = 120f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val strokeWidth: Float = 0f,
    val strokeColor: Int = 0xFF000000.toInt(),
    val shadow: Boolean = false,
    val align: Int = 1, // 0 left, 1 center, 2 right
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
)

/**
 * One layer. Layers are immutable: edits make a new bitmap and a new Layer,
 * so any older list of layers stays a valid undo snapshot.
 * Every bitmap is canvas-sized. A text layer keeps its [text] spec and its
 * bitmap is just the rendered result.
 */
data class Layer(
    val id: Long,
    val name: String,
    val bitmap: Bitmap,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blend: Blend = Blend.Normal,
    val text: TextSpec? = null,
    /** Lock all: no painting, moving or adjusting. */
    val locked: Boolean = false,
    val lockPixels: Boolean = false,
    val lockPosition: Boolean = false,
    val lockTransparent: Boolean = false,
    /** Fill opacity: fades the pixels but not the layer styles. */
    val fill: Float = 1f,
    /** Adjustment layer: no pixels of its own, changes everything below it. */
    val adjust: AdjSpec? = null,
    /** Group (folder). Its children have parent = this id and sit right below it. */
    val isGroup: Boolean = false,
    val collapsed: Boolean = false,
    val parent: Long? = null,
    /** Layer mask (ALPHA_8): opaque = visible, clear = hidden. */
    val mask: Bitmap? = null,
    val maskEnabled: Boolean = true,
    /** Layer styles (fx). */
    val style: LayerStyle? = null,
) {
    val canPaint: Boolean get() = !locked && !lockPixels && adjust == null && !isGroup
    val canMove: Boolean get() = !locked && !lockPosition && adjust == null && !isGroup
    val kind: String
        get() = when {
            isGroup -> "Group"
            adjust != null -> "Adjustment"
            text != null -> "Text"
            else -> "Pixel"
        }
}
