package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Rail groups, like Photoshop's grouped tool buttons. */
enum class ToolGroup(val label: String) {
    Move("Move"), Marquee("Select"), Lasso("Lasso"), Wand("Wand"), Crop("Crop"), Eyedropper("Picker"),
    Heal("Heal"), Brush("Brush"), Clone("Clone"), Eraser("Eraser"), Bucket("Fill"), Gradient("Gradient"),
    Blur("Blur"), Dodge("Dodge"), Text("Text"), Shape("Shape"),
}

enum class Tool(val label: String, val short: String, val group: ToolGroup) {
    Move("Move", "Move", ToolGroup.Move),
    Marquee("Marquee", "Select", ToolGroup.Marquee),
    Lasso("Lasso", "Lasso", ToolGroup.Lasso),
    Wand("Magic Wand", "Wand", ToolGroup.Wand),
    Crop("Crop", "Crop", ToolGroup.Crop),
    Eyedropper("Eyedropper", "Picker", ToolGroup.Eyedropper),
    SpotHeal("Spot Healing Brush", "Spot Heal", ToolGroup.Heal),
    Heal("Healing Brush", "Heal", ToolGroup.Heal),
    Brush("Brush", "Brush", ToolGroup.Brush),
    Pencil("Pencil", "Pencil", ToolGroup.Brush),
    Clone("Clone Stamp", "Clone", ToolGroup.Clone),
    Eraser("Eraser", "Eraser", ToolGroup.Eraser),
    MagicEraser("Magic Eraser", "Magic", ToolGroup.Eraser),
    Bucket("Paint Bucket", "Fill", ToolGroup.Bucket),
    Gradient("Gradient", "Gradient", ToolGroup.Gradient),
    Blur("Blur", "Blur", ToolGroup.Blur),
    Sharpen("Sharpen", "Sharpen", ToolGroup.Blur),
    Smudge("Smudge", "Smudge", ToolGroup.Blur),
    Dodge("Dodge", "Dodge", ToolGroup.Dodge),
    Burn("Burn", "Burn", ToolGroup.Dodge),
    Sponge("Sponge", "Sponge", ToolGroup.Dodge),
    Text("Type", "Text", ToolGroup.Text),
    Shape("Shape", "Shape", ToolGroup.Shape);

    val isBrushLike: Boolean
        get() = this in setOf(Brush, Pencil, Eraser, Clone, Heal, SpotHeal, Blur, Sharpen, Smudge, Dodge, Burn, Sponge)
}

class EditorState(w: Int, h: Int, initial: List<Layer>, activeId: Long) {

    // ============ Document ============
    var width by mutableIntStateOf(w)
        private set
    var height by mutableIntStateOf(h)
        private set
    var layers by mutableStateOf(initial)
        private set
    var activeLayerId by mutableStateOf(activeId)
    val activeLayer: Layer? get() = layers.firstOrNull { it.id == activeLayerId }
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1

    /** One-off message for the screen to show as a toast. */
    var message by mutableStateOf<String?>(null)
    /** Bumped when the canvas size changes so the screen re-fits the view. */
    var refitRequest by mutableIntStateOf(0)
        private set

    // ============ Tools & options ============
    var tool by mutableStateOf(Tool.Brush)
    private val lastInGroup = mutableMapOf<ToolGroup, Tool>()
    var fgColor by mutableIntStateOf(Color.BLACK)
    var bgColor by mutableIntStateOf(Color.WHITE)

    var brushSize by mutableFloatStateOf(24f)
    var brushSoftness by mutableFloatStateOf(0f)
    var brushOpacity by mutableFloatStateOf(1f)
    /** Strength for dodge/burn/sponge/blur/sharpen/smudge. */
    var toolStrength by mutableFloatStateOf(0.5f)
    var spongeSaturate by mutableStateOf(false)
    var bucketTolerance by mutableFloatStateOf(32f)
    var wandTolerance by mutableFloatStateOf(32f)
    var gradientType by mutableStateOf(ImageOps.GradientType.Linear)
    var gradientToTransparent by mutableStateOf(false)
    var shapeType by mutableStateOf(ImageOps.ShapeType.Rect)
    var shapeFill by mutableStateOf(true)
    var shapeStroke by mutableFloatStateOf(12f)

    // Clone / heal source
    var cloneSource by mutableStateOf<Offset?>(null)
        private set
    var pickingSource by mutableStateOf(false)
    var cloneAligned by mutableStateOf(true)
    private var cloneOffset: Offset? = null
    /** Where the source crosshair is while painting. */
    var liveSource: Offset? = null
        private set

    // Crop
    var cropRect by mutableStateOf<Rect?>(null)
        private set
    var cropAspect by mutableStateOf<Float?>(null)
        private set

    // ============ View transform ============
    var scale by mutableFloatStateOf(1f)
    var rotation by mutableFloatStateOf(0f)
    var offset by mutableStateOf(Offset.Zero)

    // ============ Undo / history ============
    private data class Snap(val layers: List<Layer>, val w: Int, val h: Int, val label: String)

    private val undoStack = ArrayDeque<Snap>()
    private val redoStack = ArrayDeque<Snap>()
    private var currentLabel = "Open"
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var historyVersion by mutableIntStateOf(0)
        private set

    var tick by mutableIntStateOf(0)
        private set
    private fun poke() { tick++ }

    // ============ Selection ============
    var selectionMask: Bitmap? by mutableStateOf(null)
        private set
    var selectionPath: Path? by mutableStateOf(null)
        private set
    val hasSelection: Boolean get() = selectionMask != null

    // ============ Live previews ============
    enum class StrokeKind { Paint, Erase, Shader, Heal, Spot, Replace }

    var strokeBitmap: Bitmap? = null
        private set
    var strokeActive = false
        private set
    var strokeKind = StrokeKind.Paint
        private set
    var moveMatrix: Matrix? = null
        private set
    var previewMatrix: ColorMatrix? by mutableStateOf(null)
    var dragStart: Offset? = null
        private set
    var dragEnd: Offset? = null
        private set
    var lassoPath: Path? = null
        private set

    // ---------------------------------------------------------------
    // Tools
    // ---------------------------------------------------------------

    fun selectTool(t: Tool) {
        if (tool != t) {
            cancelStroke(); cancelMove(); cancelDrag(); cancelSelectDrag()
        }
        tool = t
        lastInGroup[t.group] = t
        if (t == Tool.Crop && cropRect == null) resetCrop()
        if (t != Tool.Crop) cropRect = null
        if ((t == Tool.Clone || t == Tool.Heal) && cloneSource == null) {
            message = "Tap the spot to copy from first"
        }
    }

    fun toolForGroup(g: ToolGroup): Tool = lastInGroup[g] ?: Tool.entries.first { it.group == g }

    // ---------------------------------------------------------------
    // Undo / redo / history
    // ---------------------------------------------------------------

    private fun commit(newLayers: List<Layer>, label: String) {
        undoStack.addLast(Snap(layers, width, height, currentLabel))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        layers = newLayers
        currentLabel = label
        afterHistoryChange()
    }

    private fun commitResize(newLayers: List<Layer>, nw: Int, nh: Int, label: String) {
        undoStack.addLast(Snap(layers, width, height, currentLabel))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        applySize(nw, nh)
        layers = newLayers
        currentLabel = label
        afterHistoryChange()
    }

    private fun applySize(nw: Int, nh: Int) {
        if (nw != width || nh != height) {
            width = nw; height = nh
            selectionMask = null; selectionPath = null
            cloneSource = null; cloneOffset = null
            if (tool == Tool.Crop) resetCrop() else cropRect = null
            refitRequest++
        }
    }

    private fun afterHistoryChange() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
        historyVersion++
        poke()
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(Snap(layers, width, height, currentLabel))
        restore(prev)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(Snap(layers, width, height, currentLabel))
        restore(next)
    }

    private fun restore(s: Snap) {
        applySize(s.w, s.h)
        layers = s.layers
        currentLabel = s.label
        if (layers.none { it.id == activeLayerId }) activeLayerId = layers.lastOrNull()?.id ?: -1
        afterHistoryChange()
    }

    /** All history steps, oldest first, with the index of the current one. */
    fun historyEntries(): Pair<List<String>, Int> {
        val list = undoStack.map { it.label } + currentLabel + redoStack.reversed().map { it.label }
        return list to undoStack.size
    }

    fun jumpToHistory(index: Int) {
        while (undoStack.size > index && undoStack.isNotEmpty()) undo()
        while (undoStack.size < index && redoStack.isNotEmpty()) redo()
    }

    private fun replaceLayer(id: Long, label: String, change: (Layer) -> Layer) {
        commit(layers.map { if (it.id == id) change(it) else it }, label)
    }

    private fun blankBitmap() = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    // ---------------------------------------------------------------
    // Layers
    // ---------------------------------------------------------------

    private fun insertAboveActive(layer: Layer, label: String) {
        val idx = layers.indexOfFirst { it.id == activeLayerId }.let { if (it < 0) layers.size else it + 1 }
        commit(layers.toMutableList().apply { add(idx, layer) }, label)
        activeLayerId = layer.id
    }

    fun addLayer(name: String = "Layer ${layers.size + 1}") {
        insertAboveActive(Layer(nextId++, name, blankBitmap()), "New Layer")
    }

    fun deleteLayer(id: Long) {
        if (layers.size <= 1) return
        val idx = layers.indexOfFirst { it.id == id }
        if (idx < 0) return
        val list = layers.toMutableList().apply { removeAt(idx) }
        commit(list, "Delete Layer")
        if (activeLayerId == id) activeLayerId = list[(idx - 1).coerceAtLeast(0)].id
    }

    fun duplicateLayer(id: Long) {
        val idx = layers.indexOfFirst { it.id == id }
        if (idx < 0) return
        val src = layers[idx]
        val copy = src.copy(id = nextId++, name = "${src.name} copy", bitmap = src.bitmap.copy(Bitmap.Config.ARGB_8888, true))
        commit(layers.toMutableList().apply { add(idx + 1, copy) }, "Duplicate Layer")
        activeLayerId = copy.id
    }

    fun moveLayer(id: Long, up: Boolean) {
        val idx = layers.indexOfFirst { it.id == id }
        val target = if (up) idx + 1 else idx - 1
        if (idx < 0 || target !in layers.indices) return
        val list = layers.toMutableList()
        val tmp = list[idx]; list[idx] = list[target]; list[target] = tmp
        commit(list, "Reorder Layers")
    }

    fun toggleVisible(id: Long) = replaceLayer(id, "Show/Hide Layer") { it.copy(visible = !it.visible) }
    fun toggleLocked(id: Long) = replaceLayer(id, "Lock Layer") { it.copy(locked = !it.locked) }
    fun setBlend(id: Long, blend: Blend) = replaceLayer(id, "Blend: ${blend.label}") { it.copy(blend = blend) }
    fun rename(id: Long, name: String) = replaceLayer(id, "Rename Layer") { it.copy(name = name.ifBlank { it.name }) }

    fun setOpacityLive(id: Long, value: Float) {
        layers = layers.map { if (it.id == id) it.copy(opacity = value) else it }
        poke()
    }

    fun commitOpacity(id: Long, before: Float) {
        undoStack.addLast(Snap(layers.map { if (it.id == id) it.copy(opacity = before) else it }, width, height, currentLabel))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        currentLabel = "Layer Opacity"
        afterHistoryChange()
    }

    fun mergeDown(id: Long) {
        val idx = layers.indexOfFirst { it.id == id }
        if (idx <= 0) return
        val top = layers[idx]
        val below = layers[idx - 1]
        val out = below.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        if (top.visible) Canvas(out).drawBitmap(top.bitmap, 0f, 0f, layerPaint(top))
        val merged = below.copy(bitmap = out, text = null)
        val list = layers.toMutableList().apply { removeAt(idx); set(idx - 1, merged) }
        commit(list, "Merge Down")
        activeLayerId = merged.id
    }

    fun flattenAll() {
        val layer = Layer(nextId++, "Background", flatten(null))
        commit(listOf(layer), "Flatten Image")
        activeLayerId = layer.id
    }

    fun placeImage(img: Bitmap, name: String = "Photo") {
        val s = minOf(width * 0.7f / img.width, height * 0.7f / img.height, 1f)
        val w = img.width * s
        val h = img.height * s
        val bmp = blankBitmap()
        val dst = RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        Canvas(bmp).drawBitmap(img, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        insertAboveActive(Layer(nextId++, name, bmp), "Place Image")
        selectTool(Tool.Move)
    }

    fun addOverlay(kind: OverlayKind) {
        val layer = Layer(nextId++, kind.label, kind.render(width, height), opacity = kind.opacity, blend = kind.blend)
        commit(layers + layer, "Overlay: ${kind.label}")
        activeLayerId = layer.id
    }

    // ---------------------------------------------------------------
    // Text layers
    // ---------------------------------------------------------------

    fun addText(spec: TextSpec) {
        val name = spec.text.lineSequence().first().take(24).ifBlank { "Text" }
        insertAboveActive(Layer(nextId++, name, TextRenderer.render(spec, width, height), text = spec), "Add Text")
    }

    fun updateText(id: Long, spec: TextSpec, label: String = "Edit Text") {
        val name = spec.text.lineSequence().first().take(24).ifBlank { "Text" }
        replaceLayer(id, label) { it.copy(text = spec, name = name, bitmap = TextRenderer.render(spec, width, height)) }
    }

    // ---------------------------------------------------------------
    // Brush-type strokes (paint, erase, clone, heal, retouch)
    // ---------------------------------------------------------------

    private var strokeCanvas: Canvas? = null
    private var strokeTool = Tool.Brush
    private var lastPoint: Offset? = null
    private var lastPressure = 1f
    private var effectSource: Bitmap? = null
    private var strokeStartPoint = Offset.Zero

    // Smudge
    private var smudgeBuf: Bitmap? = null
    private var smudgeTmp: Bitmap? = null
    private var smudgeMask: Paint? = null

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Returns false when nothing was started (locked layer, or this tap set a clone source). */
    fun beginStroke(p: Offset, pressure: Float): Boolean {
        val t = tool
        if ((t == Tool.Clone || t == Tool.Heal) && (cloneSource == null || pickingSource)) {
            cloneSource = p
            cloneOffset = null
            pickingSource = false
            message = "Source set. Now paint where you want to copy it."
            poke()
            return false
        }
        val layer = activeLayer ?: return false
        if (!layer.visible || layer.locked) {
            message = if (layer.locked) "This layer is locked" else "This layer is hidden"
            return false
        }
        if (layer.text != null) rasterize(layer.id)
        val base = activeLayer!!.bitmap

        strokeTool = t
        strokeKind = when (t) {
            Tool.Eraser -> StrokeKind.Erase
            Tool.Clone, Tool.Blur, Tool.Sharpen, Tool.Dodge, Tool.Burn, Tool.Sponge -> StrokeKind.Shader
            Tool.Heal -> StrokeKind.Heal
            Tool.SpotHeal -> StrokeKind.Spot
            Tool.Smudge -> StrokeKind.Replace
            else -> StrokeKind.Paint
        }

        if (strokeKind == StrokeKind.Replace) {
            val work = base.copy(Bitmap.Config.ARGB_8888, true)
            strokeBitmap = work
            strokeCanvas = Canvas(work).also { c -> selectionPath?.let { c.clipPath(it) } }
            val d = max(4, brushSize.roundToInt())
            smudgeBuf = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
            smudgeTmp = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
            val hard = (1f - brushSoftness).coerceIn(0f, 0.95f)
            smudgeMask = Paint().apply {
                shader = RadialGradient(
                    d / 2f, d / 2f, d / 2f,
                    intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                    floatArrayOf(0f, hard, 1f), Shader.TileMode.CLAMP,
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            grabSmudge(work, p)
        } else {
            val sb = strokeBitmap?.takeIf { it.width == width && it.height == height && it.isMutable && strokeKind != StrokeKind.Replace }
                ?: blankBitmap()
            sb.eraseColor(Color.TRANSPARENT)
            strokeBitmap = sb
            strokeCanvas = Canvas(sb).also { c -> selectionPath?.let { c.clipPath(it) } }
        }

        // Pixels that clone/retouch strokes paint with.
        effectSource = when (t) {
            Tool.Clone, Tool.Heal -> base
            Tool.Blur -> Retouch.blur(base, 6f + 20f * toolStrength)
            Tool.Sharpen -> Retouch.sharpen(base, 0.5f + 1.5f * toolStrength)
            Tool.Dodge -> ImageOps.applyMatrix(base, Adjust(exposure = 0.25f + 0.75f * toolStrength).matrix())
            Tool.Burn -> ImageOps.applyMatrix(base, Adjust(exposure = -(0.25f + 0.75f * toolStrength)).matrix())
            Tool.Sponge -> ImageOps.applyMatrix(
                base,
                ColorMatrix().apply { setSaturation(if (spongeSaturate) 1f + 1.5f * toolStrength else 1f - toolStrength) },
            )
            else -> null
        }

        if (t == Tool.Clone || t == Tool.Heal) {
            val src = cloneSource!!
            val off = if (cloneAligned && cloneOffset != null) cloneOffset!! else src - p
            cloneOffset = off
            liveSource = p + off
        }

        strokeActive = true
        strokeStartPoint = p
        lastPoint = p
        lastPressure = pressure
        segment(p, p, pressure, pressure)
        return true
    }

    fun continueStroke(p: Offset, pressure: Float) {
        val from = lastPoint ?: return
        if ((p - from).getDistance() < 0.5f) return
        segment(from, p, lastPressure, pressure)
        lastPoint = p
        lastPressure = pressure
        cloneOffset?.let { if (strokeTool == Tool.Clone || strokeTool == Tool.Heal) liveSource = p + it }
    }

    fun endStroke() {
        if (!strokeActive) return
        val layer = activeLayer
        val sb = strokeBitmap
        val kind = strokeKind
        strokeActive = false
        strokeCanvas = null
        lastPoint = null
        liveSource = null
        smudgeBuf = null; smudgeTmp = null; smudgeMask = null
        val src = effectSource
        effectSource = null
        if (layer == null || sb == null) { poke(); return }

        val mask = selectionMask
        val wandOnly = mask != null && selectionPath == null
        val label = strokeTool.label

        val out: Bitmap = when (kind) {
            StrokeKind.Replace -> {
                strokeBitmap = null
                if (wandOnly) ImageOps.blendThroughMask(layer.bitmap, sb, mask!!) else sb
            }
            StrokeKind.Spot -> {
                val m = if (wandOnly) ImageOps.cutWithMask(sb, mask!!) else sb
                Retouch.spotHeal(layer.bitmap, m, brushSize)
            }
            else -> {
                if (kind == StrokeKind.Heal && src != null) {
                    val off = cloneOffset ?: Offset.Zero
                    Retouch.heal(layer.bitmap, src, sb, off.x.roundToInt(), off.y.roundToInt(), brushSize)
                }
                if (wandOnly) {
                    Canvas(sb).drawBitmap(mask!!, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
                }
                val o = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                Canvas(o).drawBitmap(sb, 0f, 0f, strokeCompositePaint())
                o
            }
        }
        if (src != null && src !== layer.bitmap) src.recycle()
        commit(layers.map { if (it.id == layer.id) it.copy(bitmap = out) else it }, label)
    }

    fun cancelStroke() {
        if (strokeKind == StrokeKind.Replace) strokeBitmap = null
        strokeActive = false
        strokeCanvas = null
        lastPoint = null
        liveSource = null
        effectSource?.let { if (it !== activeLayer?.bitmap) it.recycle() }
        effectSource = null
        poke()
    }

    /** How the live stroke layer combines with the layer under it. */
    fun strokeCompositePaint(): Paint = Paint().apply {
        val a = when (strokeKind) {
            StrokeKind.Shader -> if (strokeTool == Tool.Clone) brushOpacity else 1f
            StrokeKind.Heal -> 1f
            else -> brushOpacity
        }
        alpha = (a * 255).toInt().coerceIn(0, 255)
        if (strokeKind == StrokeKind.Erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    private fun segment(a: Offset, b: Offset, pa: Float, pb: Float) {
        val c = strokeCanvas ?: return
        val pressure = ((pa + pb) / 2f).coerceIn(0.15f, 1.5f)
        val w = (brushSize * pressure).coerceAtLeast(1f)

        if (strokeKind == StrokeKind.Replace) {
            smudgeAlong(c, a, b)
            poke()
            return
        }

        strokePaint.strokeWidth = w
        strokePaint.isAntiAlias = strokeTool != Tool.Pencil
        strokePaint.shader = null
        strokePaint.colorFilter = null
        strokePaint.maskFilter = if (brushSoftness > 0.01f && strokeTool != Tool.Pencil) {
            BlurMaskFilter((w / 2f * brushSoftness).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        } else null

        when (strokeKind) {
            StrokeKind.Erase, StrokeKind.Spot -> strokePaint.color = Color.BLACK
            StrokeKind.Paint -> strokePaint.color = fgColor or 0xFF000000.toInt()
            StrokeKind.Shader, StrokeKind.Heal -> {
                val src = effectSource ?: return
                strokePaint.color = Color.BLACK
                // Retouch tools build up gently; clone paints at full strength.
                if (strokeTool != Tool.Clone && strokeTool != Tool.Heal) {
                    strokePaint.alpha = (90 + 165 * toolStrength).toInt().coerceIn(0, 255)
                }
                val off = if (strokeTool == Tool.Clone || strokeTool == Tool.Heal) (cloneOffset ?: Offset.Zero) else Offset.Zero
                strokePaint.shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setTranslate(-off.x, -off.y) })
                }
            }
            StrokeKind.Replace -> Unit
        }
        c.drawLine(a.x, a.y, b.x, b.y, strokePaint)
        poke()
    }

    private fun grabSmudge(work: Bitmap, p: Offset) {
        val buf = smudgeBuf ?: return
        buf.eraseColor(0)
        Canvas(buf).drawBitmap(work, -(p.x - buf.width / 2f), -(p.y - buf.height / 2f), null)
    }

    private fun smudgeAlong(c: Canvas, a: Offset, b: Offset) {
        val buf = smudgeBuf ?: return
        val tmp = smudgeTmp ?: return
        val mask = smudgeMask ?: return
        val work = strokeBitmap ?: return
        val len = (b - a).getDistance()
        val step = max(1f, buf.width * 0.12f)
        var d = if (len == 0f) 0f else step
        while (d <= len) {
            val t = if (len == 0f) 0f else d / len
            val pt = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            Retouch.dab(c, buf, tmp, pt.x, pt.y, 0.25f + 0.7f * toolStrength, mask)
            grabSmudge(work, pt)
            d += step
            if (len == 0f) break
        }
    }

    fun rasterize(id: Long) {
        layers = layers.map { if (it.id == id) it.copy(text = null) else it }
    }

    fun clearCloneSource() {
        cloneSource = null
        cloneOffset = null
        pickingSource = true
        message = "Tap the spot to copy from"
    }

    // ---------------------------------------------------------------
    // Move / free transform
    // ---------------------------------------------------------------

    enum class MoveMode { Translate, Scale, Rotate }

    private var boundsCache: Pair<Bitmap, RectF?>? = null
    private var moveMode = MoveMode.Translate
    private var moveStart = Offset.Zero
    private var movePivot = Offset.Zero

    fun activeBounds(): RectF? {
        val l = activeLayer ?: return null
        l.text?.let { return TextRenderer.bounds(it) }
        val cached = boundsCache
        if (cached != null && cached.first === l.bitmap) return cached.second
        val b = ImageOps.contentBounds(l.bitmap)
        boundsCache = l.bitmap to b
        return b
    }

    private fun pivotFor(l: Layer, b: RectF): Offset =
        l.text?.let { Offset(it.x, it.y) } ?: Offset(b.centerX(), b.centerY())

    fun moveBoxCorners(): List<Offset>? {
        val l = activeLayer ?: return null
        val pts: FloatArray = if (l.text != null) {
            TextRenderer.corners(l.text).flatMap { listOf(it.first, it.second) }.toFloatArray()
        } else {
            val b = activeBounds() ?: return null
            floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom)
        }
        moveMatrix?.mapPoints(pts)
        return listOf(Offset(pts[0], pts[1]), Offset(pts[2], pts[3]), Offset(pts[4], pts[5]), Offset(pts[6], pts[7]))
    }

    fun beginMove(p: Offset, handleRadius: Float): Boolean {
        val l = activeLayer ?: return false
        if (l.locked || !l.visible) return false
        val b = activeBounds() ?: return false
        val corners = moveBoxCorners() ?: return false
        movePivot = pivotFor(l, b)
        val topMid = (corners[0] + corners[1]) / 2f
        moveMode = when {
            (p - corners[2]).getDistance() < handleRadius -> MoveMode.Scale
            (p - rotateHandle(corners)).getDistance() < handleRadius || (p - topMid).getDistance() < handleRadius * 0.6f -> MoveMode.Rotate
            else -> MoveMode.Translate
        }
        moveStart = p
        moveMatrix = Matrix()
        poke()
        return true
    }

    fun rotateHandle(corners: List<Offset>): Offset {
        val topMid = (corners[0] + corners[1]) / 2f
        val botMid = (corners[3] + corners[2]) / 2f
        val dir = topMid - botMid
        val len = dir.getDistance().coerceAtLeast(1f)
        return topMid + dir / len * maxOf(40f, len * 0.12f)
    }

    fun continueMove(p: Offset) {
        val m = Matrix()
        val c = movePivot
        when (moveMode) {
            MoveMode.Translate -> { val d = p - moveStart; m.setTranslate(d.x, d.y) }
            MoveMode.Scale -> {
                val s0 = (moveStart - c).getDistance().coerceAtLeast(1f)
                val s = ((p - c).getDistance() / s0).coerceIn(0.02f, 50f)
                m.setScale(s, s, c.x, c.y)
            }
            MoveMode.Rotate -> {
                val a0 = atan2(moveStart.y - c.y, moveStart.x - c.x)
                val a1 = atan2(p.y - c.y, p.x - c.x)
                m.setRotate(Math.toDegrees((a1 - a0).toDouble()).toFloat(), c.x, c.y)
            }
        }
        moveMatrix = m
        poke()
    }

    fun endMove() {
        val m = moveMatrix ?: return
        moveMatrix = null
        val l = activeLayer ?: run { poke(); return }
        if (m.isIdentity) { poke(); return }
        val label = when (moveMode) { MoveMode.Translate -> "Move"; MoveMode.Scale -> "Scale"; MoveMode.Rotate -> "Rotate" }
        val spec = l.text
        if (spec != null) {
            val pts = floatArrayOf(spec.x, spec.y)
            m.mapPoints(pts)
            val v = FloatArray(9).also { m.getValues(it) }
            val s = hypot(v[Matrix.MSCALE_X], v[Matrix.MSKEW_Y])
            val r = Math.toDegrees(atan2(v[Matrix.MSKEW_Y], v[Matrix.MSCALE_X]).toDouble()).toFloat()
            updateText(l.id, spec.copy(x = pts[0], y = pts[1], scale = spec.scale * s, rotation = spec.rotation + r), label)
        } else {
            val out = blankBitmap()
            Canvas(out).drawBitmap(l.bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            replaceLayer(l.id, label) { it.copy(bitmap = out) }
        }
    }

    fun cancelMove() { moveMatrix = null; poke() }

    // ---------------------------------------------------------------
    // Crop & canvas rotate / flip
    // ---------------------------------------------------------------

    private enum class CropHandle { TL, TR, BR, BL, L, T, R, B, Inside }

    private var cropHandle: CropHandle? = null
    private var cropStartRect: Rect? = null
    private var cropStartPoint = Offset.Zero

    fun resetCrop() {
        cropAspect = null
        cropRect = Rect(0f, 0f, width.toFloat(), height.toFloat())
    }

    /** null = free; 0 = original ratio. */
    fun setCropAspectRatio(ratio: Float?) {
        val r = if (ratio == 0f) width.toFloat() / height else ratio
        cropAspect = r
        if (r == null) return
        val cur = cropRect ?: Rect(0f, 0f, width.toFloat(), height.toFloat())
        var w = cur.width
        var h = w / r
        if (h > height) { h = height.toFloat(); w = h * r }
        if (w > width) { w = width.toFloat(); h = w / r }
        val cx = cur.center.x.coerceIn(w / 2, width - w / 2)
        val cy = cur.center.y.coerceIn(h / 2, height - h / 2)
        cropRect = Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }

    fun beginCrop(p: Offset, handleRadius: Float): Boolean {
        val r = cropRect ?: return false
        fun near(a: Offset) = (p - a).getDistance() < handleRadius
        val h = when {
            near(r.topLeft) -> CropHandle.TL
            near(r.topRight) -> CropHandle.TR
            near(r.bottomRight) -> CropHandle.BR
            near(r.bottomLeft) -> CropHandle.BL
            cropAspect == null && abs(p.x - r.left) < handleRadius && p.y in r.top..r.bottom -> CropHandle.L
            cropAspect == null && abs(p.x - r.right) < handleRadius && p.y in r.top..r.bottom -> CropHandle.R
            cropAspect == null && abs(p.y - r.top) < handleRadius && p.x in r.left..r.right -> CropHandle.T
            cropAspect == null && abs(p.y - r.bottom) < handleRadius && p.x in r.left..r.right -> CropHandle.B
            r.contains(p) -> CropHandle.Inside
            else -> null
        } ?: return false
        cropHandle = h
        cropStartRect = r
        cropStartPoint = p
        return true
    }

    fun continueCrop(raw: Offset) {
        val r0 = cropStartRect ?: return
        val h = cropHandle ?: return
        val p = Offset(raw.x.coerceIn(0f, width.toFloat()), raw.y.coerceIn(0f, height.toFloat()))
        val minSize = 16f
        cropRect = when (h) {
            CropHandle.Inside -> {
                val d = raw - cropStartPoint
                val dx = d.x.coerceIn(-r0.left, width - r0.right)
                val dy = d.y.coerceIn(-r0.top, height - r0.bottom)
                r0.translate(dx, dy)
            }
            CropHandle.L -> Rect(min(p.x, r0.right - minSize), r0.top, r0.right, r0.bottom)
            CropHandle.R -> Rect(r0.left, r0.top, max(p.x, r0.left + minSize), r0.bottom)
            CropHandle.T -> Rect(r0.left, min(p.y, r0.bottom - minSize), r0.right, r0.bottom)
            CropHandle.B -> Rect(r0.left, r0.top, r0.right, max(p.y, r0.top + minSize))
            else -> {
                val anchor = when (h) {
                    CropHandle.TL -> r0.bottomRight
                    CropHandle.TR -> r0.bottomLeft
                    CropHandle.BR -> r0.topLeft
                    else -> r0.topRight
                }
                var w = max(minSize, abs(p.x - anchor.x))
                var hh = max(minSize, abs(p.y - anchor.y))
                val a = cropAspect
                if (a != null) { if (w / hh > a) w = hh * a else hh = w / a }
                val sx = if (p.x < anchor.x) -1 else 1
                val sy = if (p.y < anchor.y) -1 else 1
                val x2 = anchor.x + sx * w
                val y2 = anchor.y + sy * hh
                Rect(min(anchor.x, x2), min(anchor.y, y2), max(anchor.x, x2), max(anchor.y, y2))
            }
        }
        poke()
    }

    fun endCrop() { cropHandle = null; cropStartRect = null }

    fun applyCrop() {
        val r = cropRect ?: return
        val left = r.left.roundToInt().coerceIn(0, width - 1)
        val top = r.top.roundToInt().coerceIn(0, height - 1)
        val right = r.right.roundToInt().coerceIn(left + 1, width)
        val bottom = r.bottom.roundToInt().coerceIn(top + 1, height)
        val nw = right - left
        val nh = bottom - top
        if (nw == width && nh == height) { message = "Drag the crop box edges first"; return }
        val list = layers.map { l ->
            val spec = l.text
            if (spec != null) {
                val s2 = spec.copy(x = spec.x - left, y = spec.y - top)
                l.copy(text = s2, bitmap = TextRenderer.render(s2, nw, nh))
            } else {
                val b = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
                Canvas(b).drawBitmap(l.bitmap, -left.toFloat(), -top.toFloat(), null)
                l.copy(bitmap = b)
            }
        }
        commitResize(list, nw, nh, "Crop")
    }

    fun rotateCanvas(clockwise: Boolean) {
        val ow = width; val oh = height
        val m = Matrix().apply {
            if (clockwise) { postRotate(90f); postTranslate(oh.toFloat(), 0f) }
            else { postRotate(-90f); postTranslate(0f, ow.toFloat()) }
        }
        val list = layers.map { l ->
            val spec = l.text
            if (spec != null) {
                val pts = floatArrayOf(spec.x, spec.y).also { m.mapPoints(it) }
                val s2 = spec.copy(x = pts[0], y = pts[1], rotation = spec.rotation + if (clockwise) 90f else -90f)
                l.copy(text = s2, bitmap = TextRenderer.render(s2, oh, ow))
            } else {
                val b = Bitmap.createBitmap(oh, ow, Bitmap.Config.ARGB_8888)
                Canvas(b).drawBitmap(l.bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG))
                l.copy(bitmap = b)
            }
        }
        commitResize(list, oh, ow, if (clockwise) "Rotate 90° CW" else "Rotate 90° CCW")
    }

    fun flipCanvas(horizontal: Boolean) {
        val m = Matrix().apply {
            if (horizontal) { postScale(-1f, 1f); postTranslate(width.toFloat(), 0f) }
            else { postScale(1f, -1f); postTranslate(0f, height.toFloat()) }
        }
        val list = layers.map { l ->
            val b = blankBitmap()
            Canvas(b).drawBitmap(l.bitmap, m, null)
            l.copy(bitmap = b, text = null)
        }
        commit(list, if (horizontal) "Flip Horizontal" else "Flip Vertical")
    }

    fun flipLayer(horizontal: Boolean) {
        val l = activeLayer ?: return
        if (l.locked) return
        val b = activeBounds() ?: return
        val m = Matrix().apply {
            if (horizontal) setScale(-1f, 1f, b.centerX(), b.centerY()) else setScale(1f, -1f, b.centerX(), b.centerY())
        }
        val out = blankBitmap()
        Canvas(out).drawBitmap(l.bitmap, m, null)
        replaceLayer(l.id, if (horizontal) "Flip Layer H" else "Flip Layer V") { it.copy(bitmap = out, text = null) }
    }

    // ---------------------------------------------------------------
    // Selections
    // ---------------------------------------------------------------

    fun beginSelectDrag(p: Offset) {
        dragStart = p; dragEnd = p
        if (tool == Tool.Lasso) lassoPath = Path().apply { moveTo(p.x, p.y) }
        poke()
    }

    fun continueSelectDrag(p: Offset) {
        dragEnd = p
        if (tool == Tool.Lasso) lassoPath?.lineTo(p.x, p.y)
        poke()
    }

    fun endSelectDrag() {
        val a = dragStart; val b = dragEnd
        val path: Path? = when {
            a == null || b == null -> null
            tool == Tool.Lasso -> lassoPath?.apply { close() }
            (b - a).getDistance() < 4f -> null
            else -> Path().apply { addRect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y), Path.Direction.CW) }
        }
        dragStart = null; dragEnd = null; lassoPath = null
        if (path == null) { deselect(); return }
        val bounds = RectF().also { path.computeBounds(it, true) }
        if (bounds.width() < 4f || bounds.height() < 4f) { deselect(); return }
        selectionPath = path
        selectionMask = ImageOps.maskFromPath(path, width, height)
        poke()
    }

    fun cancelSelectDrag() { dragStart = null; dragEnd = null; lassoPath = null; poke() }

    fun magicWand(p: Offset) {
        val l = activeLayer ?: return
        val mask = ImageOps.floodMask(l.bitmap, p.x.toInt(), p.y.toInt(), wandTolerance.toInt()) ?: return
        selectionPath = null
        selectionMask = mask
        poke()
    }

    fun selectAll() {
        selectionPath = Path().apply { addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW) }
        selectionMask = ImageOps.fullMask(width, height)
        poke()
    }

    fun deselect() {
        selectionMask = null
        selectionPath = null
        poke()
    }

    fun invertSelection() {
        val m = selectionMask ?: return selectAll()
        selectionMask = ImageOps.invertMask(m)
        selectionPath = selectionPath?.let { old ->
            Path().apply {
                addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
                op(old, Path.Op.DIFFERENCE)
            }
        }
        poke()
    }

    fun selectLayerPixels(id: Long) {
        val l = layers.firstOrNull { it.id == id } ?: return
        selectionPath = null
        selectionMask = l.bitmap.extractAlpha()
        poke()
    }

    fun deleteInSelection() {
        val l = activeLayer ?: return
        val m = selectionMask ?: return
        if (l.locked) return
        replaceLayer(l.id, "Delete Pixels") { it.copy(bitmap = ImageOps.clearWithMask(l.bitmap, m), text = null) }
    }

    fun fillSelection(color: Int = fgColor) {
        val l = activeLayer ?: return
        if (l.locked) return
        val m = selectionMask ?: ImageOps.fullMask(width, height)
        val fill = blankBitmap()
        Canvas(fill).drawBitmap(m, 0f, 0f, Paint().apply { this.color = color })
        val out = l.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(fill, 0f, 0f, null)
        fill.recycle()
        replaceLayer(l.id, "Fill") { it.copy(bitmap = out, text = null) }
    }

    fun selectionToNewLayer(cut: Boolean) {
        val l = activeLayer ?: return
        val m = selectionMask ?: return
        val piece = ImageOps.cutWithMask(l.bitmap, m)
        val newLayer = Layer(nextId++, if (cut) "Cut" else "Copy", piece)
        val idx = layers.indexOfFirst { it.id == l.id }
        val list = layers.toMutableList()
        if (cut && !l.locked) list[idx] = l.copy(bitmap = ImageOps.clearWithMask(l.bitmap, m), text = null)
        list.add(idx + 1, newLayer)
        commit(list, if (cut) "Layer via Cut" else "Layer via Copy")
        activeLayerId = newLayer.id
        deselect()
    }

    // ---------------------------------------------------------------
    // Bucket, magic eraser, gradient, shapes, eyedropper
    // ---------------------------------------------------------------

    fun bucket(p: Offset) {
        val l = activeLayer ?: return
        if (l.locked || !l.visible) return
        val out = ImageOps.bucketFill(
            l.bitmap, p.x.toInt(), p.y.toInt(), fgColor or 0xFF000000.toInt(), bucketTolerance.toInt(), selectionMask,
        ) ?: return
        replaceLayer(l.id, "Paint Bucket") { it.copy(bitmap = out, text = null) }
    }

    fun magicErase(p: Offset) {
        val l = activeLayer ?: return
        if (l.locked || !l.visible) return
        var region = ImageOps.floodMask(l.bitmap, p.x.toInt(), p.y.toInt(), bucketTolerance.toInt()) ?: return
        selectionMask?.let { region = ImageOps.cutMask(region, it) }
        replaceLayer(l.id, "Magic Eraser") { it.copy(bitmap = ImageOps.clearWithMask(l.bitmap, region), text = null) }
    }

    fun beginDrag(p: Offset) { dragStart = p; dragEnd = p; poke() }
    fun continueDrag(p: Offset) { dragEnd = p; poke() }
    fun cancelDrag() { dragStart = null; dragEnd = null; poke() }

    fun endGradient() {
        val a = dragStart; val b = dragEnd
        dragStart = null; dragEnd = null
        val l = activeLayer
        if (a == null || b == null || l == null || l.locked || (b - a).getDistance() < 3f) { poke(); return }
        val c0 = fgColor or 0xFF000000.toInt()
        val c1 = if (gradientToTransparent) (fgColor and 0x00FFFFFF) else (bgColor or 0xFF000000.toInt())
        val out = ImageOps.drawGradient(l.bitmap, a.x, a.y, b.x, b.y, c0, c1, gradientType, selectionMask)
        replaceLayer(l.id, "Gradient") { it.copy(bitmap = out, text = null) }
    }

    fun endShape() {
        val a = dragStart; val b = dragEnd
        dragStart = null; dragEnd = null
        if (a == null || b == null || (b - a).getDistance() < 3f) { poke(); return }
        val bmp = blankBitmap()
        ImageOps.drawShape(Canvas(bmp), shapeType, a.x, a.y, b.x, b.y, shapeFill, fgColor or 0xFF000000.toInt(), shapeStroke)
        insertAboveActive(Layer(nextId++, shapeType.label, bmp), "Shape")
    }

    fun pickColor(p: Offset) {
        val flat = flatten(Color.WHITE)
        ImageOps.pixelAt(flat, p.x.toInt(), p.y.toInt())?.let { fgColor = it or 0xFF000000.toInt() }
        flat.recycle()
    }

    // ---------------------------------------------------------------
    // Adjustments, looks, background removal
    // ---------------------------------------------------------------

    fun applyMatrix(m: ColorMatrix, label: String = "Adjustment") {
        previewMatrix = null
        val l = activeLayer ?: return
        if (l.locked) return
        val adjusted = ImageOps.applyMatrix(l.bitmap, m)
        val mask = selectionMask
        val out = if (mask != null) ImageOps.blendThroughMask(l.bitmap, adjusted, mask).also { adjusted.recycle() } else adjusted
        replaceLayer(l.id, label) { it.copy(bitmap = out, text = null) }
    }

    fun replaceActiveBitmap(bmp: Bitmap, label: String = "Remove Background") {
        val l = activeLayer ?: return
        val fitted = if (bmp.width == width && bmp.height == height) bmp
        else Bitmap.createScaledBitmap(bmp, width, height, true)
        replaceLayer(l.id, label) { it.copy(bitmap = fitted.copy(Bitmap.Config.ARGB_8888, true), text = null) }
    }

    // ---------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------

    fun layerPaint(l: Layer, filter: Boolean = true): Paint = Paint().apply {
        isFilterBitmap = filter
        alpha = (l.opacity * 255).toInt().coerceIn(0, 255)
        l.blend.mode?.let { blendMode = it }
    }

    private val spotPreviewPaint = Paint().apply {
        colorFilter = PorterDuffColorFilter(0x99FF3B6B.toInt(), PorterDuff.Mode.SRC_IN)
    }

    fun drawDocument(c: Canvas, live: Boolean, smooth: Boolean = true) {
        val w = width.toFloat(); val h = height.toFloat()
        c.saveLayer(0f, 0f, w, h, null)
        for (l in layers) {
            if (!l.visible) continue
            val paint = layerPaint(l, smooth)
            val isActive = live && l.id == activeLayerId
            val pm = if (isActive) previewMatrix else null
            if (pm != null) paint.colorFilter = ColorMatrixColorFilter(pm)
            val mm = if (isActive) moveMatrix else null
            val sb = strokeBitmap
            when {
                mm != null -> {
                    c.saveLayer(0f, 0f, w, h, paint)
                    c.drawBitmap(l.bitmap, mm, Paint(Paint.FILTER_BITMAP_FLAG))
                    c.restore()
                }
                isActive && strokeActive && sb != null && strokeKind == StrokeKind.Replace -> {
                    c.drawBitmap(sb, 0f, 0f, paint)
                }
                isActive && strokeActive && sb != null && strokeKind == StrokeKind.Spot -> {
                    c.drawBitmap(l.bitmap, 0f, 0f, paint)
                    c.drawBitmap(sb, 0f, 0f, spotPreviewPaint)
                }
                isActive && strokeActive && sb != null -> {
                    c.saveLayer(0f, 0f, w, h, paint)
                    c.drawBitmap(l.bitmap, 0f, 0f, null)
                    c.saveLayer(0f, 0f, w, h, strokeCompositePaint())
                    c.drawBitmap(sb, 0f, 0f, null)
                    val mask = selectionMask
                    if (mask != null && selectionPath == null) {
                        c.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
                    }
                    c.restore()
                    c.restore()
                }
                else -> c.drawBitmap(l.bitmap, 0f, 0f, paint)
            }
        }
        c.restore()
    }

    fun flatten(background: Int? = null): Bitmap {
        val out = blankBitmap()
        val c = Canvas(out)
        if (background != null) c.drawColor(background)
        drawDocument(c, live = false)
        return out
    }

    // ---------------------------------------------------------------
    // View
    // ---------------------------------------------------------------

    fun fitToScreen(viewW: Float, viewH: Float) {
        if (viewW <= 0f || viewH <= 0f) return
        val s = minOf(viewW / width, viewH / height) * 0.94f
        scale = s
        rotation = 0f
        offset = Offset((viewW - width * s) / 2f, (viewH - height * s) / 2f)
    }

    fun toCanvas(p: Offset): Offset {
        val d = p - offset
        val rad = Math.toRadians(-rotation.toDouble())
        val c = Math.cos(rad).toFloat()
        val s = Math.sin(rad).toFloat()
        return Offset((d.x * c - d.y * s) / scale, (d.x * s + d.y * c) / scale)
    }

    fun toScreen(p: Offset): Offset {
        val rad = Math.toRadians(rotation.toDouble())
        val c = Math.cos(rad).toFloat()
        val s = Math.sin(rad).toFloat()
        val x = p.x * scale
        val y = p.y * scale
        return offset + Offset(x * c - y * s, x * s + y * c)
    }

    fun applyTransform(prevCentroid: Offset, centroid: Offset, zoom: Float, rotateDeg: Float) {
        val anchor = toCanvas(prevCentroid)
        scale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        rotation = (rotation + rotateDeg) % 360f
        offset += centroid - toScreen(anchor)
    }

    companion object {
        const val MAX_UNDO = 25
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 40f

        fun blank(width: Int, height: Int, bg: Int = Color.WHITE): EditorState {
            val base = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(bg) }
            val top = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            return EditorState(width, height, listOf(Layer(1, "Background", base), Layer(2, "Layer 1", top)), 2)
        }

        fun fromImage(image: Bitmap): EditorState {
            val base = image.copy(Bitmap.Config.ARGB_8888, true)
            val top = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
            return EditorState(base.width, base.height, listOf(Layer(1, "Photo", base), Layer(2, "Layer 1", top)), 2)
                .also { it.fgColor = Color.WHITE }
        }
    }
}
