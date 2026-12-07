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
    Blur("Blur"), Dodge("Dodge"), Pen("Pen"), Text("Text"), Shape("Shape"),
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
    Pen("Pen", "Pen", ToolGroup.Pen),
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
    enum class StrokeKind { Paint, Erase, Shader, Heal, Spot, Replace, Mask }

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

    private fun tinyBitmap() = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    /** Rebuilds the flat list: each group's children sit right below the group. */
    private fun rebuild(top: List<Layer>, kids: Map<Long, List<Layer>>): List<Layer> =
        top.flatMap { if (it.isGroup) (kids[it.id] ?: emptyList()) + it else listOf(it) }

    private fun kidsMap(): Map<Long, List<Layer>> =
        layers.filter { it.isGroup }.associate { g -> g.id to layers.filter { it.parent == g.id } }

    private fun insertAboveActive(layer: Layer, label: String) {
        val active = activeLayer
        val placed: Layer
        val idx: Int
        if (active == null) {
            placed = layer.copy(parent = null); idx = layers.size
        } else if (active.isGroup && !layer.isGroup) {
            placed = layer.copy(parent = active.id)
            idx = layers.indexOf(active) // top of the group's children
        } else {
            placed = layer.copy(parent = if (layer.isGroup) null else active.parent)
            idx = if (active.isGroup || active.parent == null || !layer.isGroup) layers.indexOf(active) + 1
            else layers.indexOfFirst { it.id == active.parent } + 1
        }
        commit(layers.toMutableList().apply { add(idx.coerceIn(0, size), placed) }, label)
        activeLayerId = placed.id
    }

    fun addLayer(name: String = "Layer ${layers.count { it.adjust == null && !it.isGroup } + 1}") {
        insertAboveActive(Layer(nextId++, name, blankBitmap()), "New Layer")
    }

    fun deleteLayer(id: Long) {
        val l = layers.firstOrNull { it.id == id } ?: return
        val remove = if (l.isGroup) layers.filter { it.parent == id }.map { it.id } + id else listOf(id)
        val list = layers.filter { it.id !in remove }
        if (list.none { !it.isGroup && it.adjust == null }) { message = "Can't delete the last layer"; return }
        val idx = layers.indexOf(l)
        commit(list, if (l.isGroup) "Delete Group" else "Delete Layer")
        if (activeLayerId in remove) activeLayerId = list.getOrNull((idx - remove.size).coerceIn(0, list.size - 1))?.id ?: list.last().id
    }

    fun duplicateLayer(id: Long) {
        val src = layers.firstOrNull { it.id == id } ?: return
        if (src.isGroup) {
            val gid = nextId++
            val kids = layers.filter { it.parent == id }.map { k ->
                k.copy(id = nextId++, parent = gid, bitmap = k.bitmap.copy(Bitmap.Config.ARGB_8888, true))
            }
            val group = src.copy(id = gid, name = "${src.name} copy")
            val idx = layers.indexOf(src) + 1
            commit(layers.toMutableList().apply { addAll(idx, kids + group) }, "Duplicate Group")
            activeLayerId = gid
        } else {
            val idx = layers.indexOf(src)
            val copy = src.copy(id = nextId++, name = "${src.name} copy", bitmap = src.bitmap.copy(Bitmap.Config.ARGB_8888, true))
            commit(layers.toMutableList().apply { add(idx + 1, copy) }, "Duplicate Layer")
            activeLayerId = copy.id
        }
    }

    /**
     * Moves a layer up or down among its neighbours. Layers step into a group
     * they pass over, and step out of a group at its top or bottom.
     */
    fun moveLayer(id: Long, up: Boolean) {
        val l = layers.firstOrNull { it.id == id } ?: return
        val top = topLevel().toMutableList()
        val kids = kidsMap().mapValues { it.value.toMutableList() }.toMutableMap()
        val parent = l.parent
        if (parent != null) {
            val sib = kids[parent] ?: return
            val i = sib.indexOfFirst { it.id == id }
            val j = if (up) i + 1 else i - 1
            if (j in sib.indices) {
                val t = sib[i]; sib[i] = sib[j]; sib[j] = t
            } else {
                // Step out of the group, just above or below it.
                sib.removeAt(i)
                val gi = top.indexOfFirst { it.id == parent }
                top.add(if (up) gi + 1 else gi, l.copy(parent = null))
            }
        } else {
            val i = top.indexOfFirst { it.id == id }
            val j = if (up) i + 1 else i - 1
            if (j !in top.indices) return
            val neighbour = top[j]
            if (neighbour.isGroup && !l.isGroup) {
                // Step into the group.
                top.removeAt(i)
                val sib = kids.getOrPut(neighbour.id) { mutableListOf() }
                if (up) sib.add(0, l.copy(parent = neighbour.id)) else sib.add(l.copy(parent = neighbour.id))
            } else {
                val t = top[i]; top[i] = top[j]; top[j] = t
            }
        }
        commit(rebuild(top, kids), "Reorder Layers")
    }

    fun toggleVisible(id: Long) = replaceLayer(id, "Show/Hide Layer") { it.copy(visible = !it.visible) }
    fun toggleLocked(id: Long) = replaceLayer(id, "Lock All") { it.copy(locked = !it.locked) }
    fun toggleLockPixels(id: Long) = replaceLayer(id, "Lock Pixels") { it.copy(lockPixels = !it.lockPixels) }
    fun toggleLockPosition(id: Long) = replaceLayer(id, "Lock Position") { it.copy(lockPosition = !it.lockPosition) }
    fun toggleLockTransparent(id: Long) = replaceLayer(id, "Lock Transparency") { it.copy(lockTransparent = !it.lockTransparent) }
    fun setBlend(id: Long, blend: Blend) = replaceLayer(id, "Blend: ${blend.label}") { it.copy(blend = blend) }
    fun rename(id: Long, name: String) = replaceLayer(id, "Rename Layer") { it.copy(name = name.ifBlank { it.name }) }

    // ----- Live edits (sliders): many changes, one history step -----

    private var liveBase: List<Layer>? = null

    fun liveUpdate(id: Long, change: (Layer) -> Layer) {
        if (liveBase == null) liveBase = layers
        layers = layers.map { if (it.id == id) change(it) else it }
        poke()
    }

    fun liveCommit(label: String) {
        val base = liveBase ?: return
        liveBase = null
        if (base == layers) return
        undoStack.addLast(Snap(base, width, height, currentLabel))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        currentLabel = label
        afterHistoryChange()
    }

    fun setOpacityLive(id: Long, value: Float) = liveUpdate(id) { it.copy(opacity = value) }

    @Suppress("UNUSED_PARAMETER")
    fun commitOpacity(id: Long, before: Float) = liveCommit("Layer Opacity")

    fun setFillLive(id: Long, value: Float) = liveUpdate(id) { it.copy(fill = value) }

    fun mergeDown(id: Long) {
        val idx = layers.indexOfFirst { it.id == id }
        if (idx <= 0) return
        val top = layers[idx]
        val below = layers[idx - 1]
        if (top.isGroup || below.isGroup || below.adjust != null || top.parent != below.parent) {
            message = "Merge Down needs a pixel layer right below"
            return
        }
        if (top.adjust != null) {
            // Bake the adjustment into the layer below.
            val base = blankBitmap()
            drawNode(Canvas(base), below.copy(opacity = 1f, blend = Blend.Normal), false, true)
            val out = top.adjust.apply(base)
            val merged = below.copy(bitmap = out, text = null, mask = null, style = null, fill = 1f)
            commit(layers.toMutableList().apply { removeAt(idx); set(idx - 1, merged) }, "Merge Down")
            activeLayerId = merged.id
            return
        }
        val out = blankBitmap()
        val c = Canvas(out)
        drawNode(c, below.copy(opacity = 1f, blend = Blend.Normal), false, true)
        if (top.visible) drawNode(c, top, false, true)
        val merged = below.copy(bitmap = out, text = null, mask = null, style = null, fill = 1f, opacity = below.opacity, blend = below.blend)
        commit(layers.toMutableList().apply { removeAt(idx); set(idx - 1, merged) }, "Merge Down")
        activeLayerId = merged.id
    }

    fun flattenAll() {
        val layer = Layer(nextId++, "Background", flatten(null))
        commit(listOf(layer), "Flatten Image")
        activeLayerId = layer.id
    }

    // ----- Groups -----

    /** Puts the active layer into a new group (Ctrl+G). */
    fun groupActive() {
        val l = activeLayer ?: return
        if (l.isGroup || l.parent != null) { message = "Groups can't go inside other groups yet"; return }
        val gid = nextId++
        val group = Layer(gid, "Group ${layers.count { it.isGroup } + 1}", tinyBitmap(), isGroup = true)
        val idx = layers.indexOf(l)
        val list = layers.toMutableList()
        list[idx] = l.copy(parent = gid)
        list.add(idx + 1, group)
        commit(list, "Group Layers")
        activeLayerId = gid
    }

    fun ungroup(id: Long) {
        val g = layers.firstOrNull { it.id == id && it.isGroup } ?: return
        val list = layers.filter { it.id != g.id }.map { if (it.parent == g.id) it.copy(parent = null) else it }
        commit(list, "Ungroup")
        activeLayerId = list.lastOrNull { it.parent == null }?.id ?: list.last().id
    }

    fun toggleCollapse(id: Long) {
        layers = layers.map { if (it.id == id) it.copy(collapsed = !it.collapsed) else it }
    }

    // ----- Adjustment layers -----

    fun addAdjustment(kind: AdjKind): Long {
        val l = Layer(nextId++, kind.label, tinyBitmap(), adjust = AdjSpec(kind))
        insertAboveActive(l, "New ${kind.label} Layer")
        return l.id
    }

    fun updateAdjustLive(id: Long, spec: AdjSpec) = liveUpdate(id) { it.copy(adjust = spec) }

    // ----- Masks -----

    var editingMask by mutableStateOf(false)

    fun addMask() {
        val l = activeLayer ?: return
        if (l.mask != null) { editingMask = true; return }
        val m = selectionMask?.copy(Bitmap.Config.ALPHA_8, true) ?: ImageOps.fullMask(width, height)
        replaceLayer(l.id, "Add Layer Mask") { it.copy(mask = m, maskEnabled = true) }
        editingMask = true
        if (selectionMask != null) deselect()
    }

    fun deleteMask() {
        val l = activeLayer ?: return
        if (l.mask == null) return
        replaceLayer(l.id, "Delete Layer Mask") { it.copy(mask = null) }
        editingMask = false
    }

    fun applyMask() {
        val l = activeLayer ?: return
        val m = l.mask ?: return
        if (l.adjust != null || l.isGroup) { deleteMask(); return }
        replaceLayer(l.id, "Apply Layer Mask") { it.copy(bitmap = ImageOps.cutWithMask(l.bitmap, m), mask = null, text = null) }
        editingMask = false
    }

    fun invertMask() {
        val l = activeLayer ?: return
        val m = l.mask ?: return
        replaceLayer(l.id, "Invert Mask") { it.copy(mask = ImageOps.invertMask(m)) }
    }

    fun toggleMaskEnabled() {
        val l = activeLayer ?: return
        if (l.mask == null) return
        replaceLayer(l.id, if (l.maskEnabled) "Disable Mask" else "Enable Mask") { it.copy(maskEnabled = !it.maskEnabled) }
    }

    // ----- Layer styles -----

    fun setStyleLive(id: Long, style: LayerStyle) = liveUpdate(id) { it.copy(style = style) }

    fun clearStyle(id: Long) = replaceLayer(id, "Clear Layer Style") { it.copy(style = null) }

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
        val maskEdit = editingMask && layer.mask != null
        if (maskEdit && t !in setOf(Tool.Brush, Tool.Pencil, Tool.Eraser)) {
            message = "Use Brush or Eraser to edit the mask (black hides, white shows)"
            return false
        }
        if (!layer.visible || (!maskEdit && !layer.canPaint) || (maskEdit && layer.locked)) {
            message = when {
                !layer.visible -> "This layer is hidden"
                layer.adjust != null -> "Adjustment layers have no pixels. Pick a pixel layer."
                layer.isGroup -> "Pick a layer inside the group to paint on"
                else -> "This layer is locked"
            }
            return false
        }
        if (!maskEdit && t == Tool.Eraser && layer.lockTransparent) {
            message = "Transparent pixels are locked on this layer"
            return false
        }
        if (!maskEdit && layer.text != null) rasterize(layer.id)
        val base = activeLayer!!.bitmap

        strokeTool = t
        strokeKind = if (maskEdit) StrokeKind.Mask else when (t) {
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

        if (strokeKind == StrokeKind.Mask) effectSource = null
        if (strokeKind != StrokeKind.Mask && (t == Tool.Clone || t == Tool.Heal)) {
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

        if (kind == StrokeKind.Mask) {
            val oldMask = layer.mask ?: run { poke(); return }
            val newMask = oldMask.copy(Bitmap.Config.ALPHA_8, true)
            val hide = strokeTool != Tool.Eraser && luminance(fgColor) < 0.5f
            Canvas(newMask).drawBitmap(sb, 0f, 0f, Paint().apply {
                alpha = (brushOpacity * 255).toInt().coerceIn(0, 255)
                if (hide) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            })
            commit(layers.map { if (it.id == layer.id) it.copy(mask = newMask) else it }, "Edit Mask")
            return
        }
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
        else if (activeLayer?.lockTransparent == true) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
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
            StrokeKind.Erase, StrokeKind.Spot, StrokeKind.Mask -> strokePaint.color = Color.BLACK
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
        if (!l.canMove || !l.visible) {
            if (l.adjust == null && !l.isGroup) message = "This layer's position is locked"
            return false
        }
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

    /** Redraws a layer (pixels and mask) through [m] onto a new canvas size. */
    private fun transformed(l: Layer, nw: Int, nh: Int, m: Matrix, keepText: Boolean, textRot: Float = 0f): Layer {
        val newMask = l.mask?.let { old ->
            Bitmap.createBitmap(nw, nh, Bitmap.Config.ALPHA_8).also { Canvas(it).drawBitmap(old, m, Paint(Paint.FILTER_BITMAP_FLAG)) }
        }
        if (l.adjust != null || l.isGroup) return l.copy(mask = newMask)
        val spec = l.text
        if (spec != null && keepText) {
            val pts = floatArrayOf(spec.x, spec.y).also { m.mapPoints(it) }
            val s2 = spec.copy(x = pts[0], y = pts[1], rotation = spec.rotation + textRot)
            return l.copy(text = s2, bitmap = TextRenderer.render(s2, nw, nh), mask = newMask)
        }
        val b = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
        Canvas(b).drawBitmap(l.bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return l.copy(bitmap = b, text = null, mask = newMask)
    }

    fun applyCrop() {
        val r = cropRect ?: return
        val left = r.left.roundToInt().coerceIn(0, width - 1)
        val top = r.top.roundToInt().coerceIn(0, height - 1)
        val right = r.right.roundToInt().coerceIn(left + 1, width)
        val bottom = r.bottom.roundToInt().coerceIn(top + 1, height)
        val nw = right - left
        val nh = bottom - top
        if (nw == width && nh == height) { message = "Drag the crop box edges first"; return }
        val m = Matrix().apply { setTranslate(-left.toFloat(), -top.toFloat()) }
        commitResize(layers.map { transformed(it, nw, nh, m, keepText = true) }, nw, nh, "Crop")
    }

    fun rotateCanvas(clockwise: Boolean) {
        val ow = width; val oh = height
        val m = Matrix().apply {
            if (clockwise) { postRotate(90f); postTranslate(oh.toFloat(), 0f) }
            else { postRotate(-90f); postTranslate(0f, ow.toFloat()) }
        }
        val list = layers.map { transformed(it, oh, ow, m, keepText = true, textRot = if (clockwise) 90f else -90f) }
        commitResize(list, oh, ow, if (clockwise) "Rotate 90° CW" else "Rotate 90° CCW")
    }

    fun flipCanvas(horizontal: Boolean) {
        val m = Matrix().apply {
            if (horizontal) { postScale(-1f, 1f); postTranslate(width.toFloat(), 0f) }
            else { postScale(1f, -1f); postTranslate(0f, height.toFloat()) }
        }
        commit(layers.map { transformed(it, width, height, m, keepText = false) }, if (horizontal) "Flip Horizontal" else "Flip Vertical")
    }

    fun flipLayer(horizontal: Boolean) {
        val l = activeLayer ?: return
        if (!l.canPaint) return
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
        if (!l.canPaint) return
        replaceLayer(l.id, "Delete Pixels") { it.copy(bitmap = ImageOps.clearWithMask(l.bitmap, m), text = null) }
    }

    fun fillSelection(color: Int = fgColor) {
        val l = activeLayer ?: return
        if (!l.canPaint) return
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
        if (cut && l.canPaint) list[idx] = l.copy(bitmap = ImageOps.clearWithMask(l.bitmap, m), text = null)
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
        if (!l.canPaint || !l.visible) return
        val out = ImageOps.bucketFill(
            l.bitmap, p.x.toInt(), p.y.toInt(), fgColor or 0xFF000000.toInt(), bucketTolerance.toInt(), selectionMask,
        ) ?: return
        replaceLayer(l.id, "Paint Bucket") { it.copy(bitmap = out, text = null) }
    }

    fun magicErase(p: Offset) {
        val l = activeLayer ?: return
        if (!l.canPaint || !l.visible) return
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
        if (a == null || b == null || l == null || !l.canPaint || (b - a).getDistance() < 3f) { poke(); return }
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
        if (!l.canPaint) { message = "Pick an unlocked pixel layer"; return }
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
    // Paths & Pen tool
    // ---------------------------------------------------------------

    data class SavedPath(val name: String, val path: Path?, val mask: Bitmap)

    var savedPaths by mutableStateOf(listOf<SavedPath>())
        private set
    var penPoints by mutableStateOf(listOf<Offset>())
        private set
    var penClosed by mutableStateOf(false)
        private set

    /** Tap to add a corner; tap the first point again to close the shape. */
    fun penTap(p: Offset, closeRadius: Float) {
        if (penClosed) { penPoints = emptyList(); penClosed = false }
        val pts = penPoints
        if (pts.size >= 3 && (p - pts.first()).getDistance() < closeRadius) {
            penClosed = true
        } else {
            penPoints = pts + p
        }
        poke()
    }

    fun penUndoPoint() {
        if (penClosed) penClosed = false else penPoints = penPoints.dropLast(1)
        poke()
    }

    fun penClear() { penPoints = emptyList(); penClosed = false; poke() }

    fun penPath(): Path? {
        val pts = penPoints
        if (pts.size < 2) return null
        return Path().apply {
            moveTo(pts[0].x, pts[0].y)
            pts.drop(1).forEach { lineTo(it.x, it.y) }
            if (penClosed) close()
        }
    }

    fun penToSelection() {
        val path = penPath() ?: return
        if (!penClosed) path.close()
        selectionPath = path
        selectionMask = ImageOps.maskFromPath(path, width, height)
        poke()
    }

    fun penSave() {
        val path = penPath() ?: return
        val closed = Path(path).apply { close() }
        savedPaths = savedPaths + SavedPath("Path ${savedPaths.size + 1}", path, ImageOps.maskFromPath(closed, width, height))
        message = "Path saved (see the Paths tab in Layers)"
    }

    fun saveSelectionAsPath() {
        val m = selectionMask ?: run { message = "Make a selection first"; return }
        savedPaths = savedPaths + SavedPath("Path ${savedPaths.size + 1}", selectionPath?.let { Path(it) }, m.copy(Bitmap.Config.ALPHA_8, false))
        message = "Selection saved as a path"
    }

    fun loadPath(i: Int) {
        val sp = savedPaths.getOrNull(i) ?: return
        selectionPath = sp.path?.let { Path(it).apply { close() } }
        selectionMask = sp.mask
        poke()
    }

    fun deletePath(i: Int) { savedPaths = savedPaths.filterIndexed { j, _ -> j != i } }

    fun renamePath(i: Int, name: String) {
        savedPaths = savedPaths.mapIndexed { j, p -> if (j == i) p.copy(name = name.ifBlank { p.name }) else p }
    }

    private fun drawOnActive(label: String, draw: (Canvas) -> Unit) {
        val l = activeLayer ?: return
        if (!l.canPaint) { message = "Pick an unlocked pixel layer"; return }
        val out = l.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        draw(Canvas(out))
        replaceLayer(l.id, label) { it.copy(bitmap = out, text = null) }
    }

    private fun strokePaintFor(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = brushSize
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = fgColor or 0xFF000000.toInt()
        alpha = (brushOpacity * 255).toInt().coerceIn(0, 255)
    }

    fun strokeWorkPath() { val p = penPath() ?: return; drawOnActive("Stroke Path") { it.drawPath(p, strokePaintFor()) } }

    fun fillWorkPath() {
        val p = penPath() ?: return
        val closed = Path(p).apply { close() }
        drawOnActive("Fill Path") { it.drawPath(closed, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor or 0xFF000000.toInt() }) }
    }

    fun strokeSavedPath(i: Int) {
        val sp = savedPaths.getOrNull(i) ?: return
        val path = sp.path ?: run { message = "Only Pen, Marquee and Lasso paths can be stroked"; return }
        drawOnActive("Stroke Path") { it.drawPath(path, strokePaintFor()) }
    }

    fun fillSavedPath(i: Int) {
        val sp = savedPaths.getOrNull(i) ?: return
        drawOnActive("Fill Path") { it.drawBitmap(sp.mask, 0f, 0f, Paint().apply { color = fgColor or 0xFF000000.toInt() }) }
    }

    // ---------------------------------------------------------------
    // Channels
    // ---------------------------------------------------------------

    /** Selection from a channel's brightness (0 = RGB/luminosity, 1-3 = R/G/B). */
    fun loadChannelSelection(ch: Int) {
        val flat = flatten(Color.WHITE)
        val w = flat.width; val h = flat.height
        val px = IntArray(w * h)
        flat.getPixels(px, 0, w, 0, 0, w, h)
        flat.recycle()
        for (i in px.indices) {
            val c = px[i]
            val v = when (ch) {
                1 -> (c shr 16) and 0xFF
                2 -> (c shr 8) and 0xFF
                3 -> c and 0xFF
                else -> (luminance(c) * 255).roundToInt()
            }
            px[i] = v shl 24
        }
        val argb = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        selectionMask = argb.extractAlpha()
        argb.recycle()
        selectionPath = null
        poke()
    }

    // ---------------------------------------------------------------
    // Filters
    // ---------------------------------------------------------------

    var filterPreview: Bitmap? by mutableStateOf(null)
        private set

    private fun filtered(kind: FilterKind, params: Map<String, Float>): Bitmap? {
        val l = activeLayer ?: return null
        if (!l.canPaint) return null
        val f = Filters.apply(l.bitmap, kind, params)
        val mask = selectionMask
        return if (mask != null) ImageOps.blendThroughMask(l.bitmap, f, mask).also { f.recycle() } else f
    }

    fun previewFilter(kind: FilterKind, params: Map<String, Float>) {
        val l = activeLayer
        if (l == null || !l.canPaint) {
            message = "Pick an unlocked pixel layer for filters"
            return
        }
        filterPreview = filtered(kind, params)
        poke()
    }

    fun applyFilter(kind: FilterKind, params: Map<String, Float>) {
        val l = activeLayer ?: return
        val out = filterPreview ?: filtered(kind, params) ?: return
        filterPreview = null
        replaceLayer(l.id, kind.label) { it.copy(bitmap = out, text = null) }
    }

    fun cancelFilter() { filterPreview = null; poke() }

    // ---------------------------------------------------------------
    // Library helpers
    // ---------------------------------------------------------------

    /** The active layer's visible pixels, cropped to their bounds (for saving to the Library). */
    fun activeLayerGraphic(): Bitmap? {
        val l = activeLayer ?: return null
        if (l.adjust != null || l.isGroup) return null
        val full = blankBitmap()
        drawNode(Canvas(full), l.copy(opacity = 1f, blend = Blend.Normal, visible = true), false, true)
        val b = ImageOps.contentBounds(full) ?: run { full.recycle(); return null }
        val out = Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width().toInt().coerceAtLeast(1), b.height().toInt().coerceAtLeast(1))
        return out
    }

    /** Applies a saved text style to the active text layer. Returns false if it isn't a text layer. */
    fun applyTextStyle(style: TextSpec): Boolean {
        val l = activeLayer ?: return false
        val spec = l.text ?: return false
        updateText(l.id, spec.copy(
            font = style.font, size = style.size, color = style.color,
            strokeWidth = style.strokeWidth, strokeColor = style.strokeColor, shadow = style.shadow, align = style.align,
        ), "Apply Text Style")
        return true
    }

    fun luminance(c: Int): Float = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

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

    // ---------------------------------------------------------------
    // Compositing: groups, adjustment layers, masks, styles, fill
    // ---------------------------------------------------------------

    /** Screen-only view of one channel: 0 = RGB, 1 = red, 2 = green, 3 = blue. */
    var channelView by mutableIntStateOf(0)

    fun channelMatrix(): ColorMatrix? = when (channelView) {
        1 -> ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        2 -> ColorMatrix(floatArrayOf(0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        3 -> ColorMatrix(floatArrayOf(0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        else -> null
    }

    private val dstIn = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val styleCache = HashMap<Long, Pair<Triple<Bitmap, LayerStyle, Float>, Bitmap>>()
    private val lutCache = HashMap<Long, Pair<String, Bitmap>>()

    fun topLevel(): List<Layer> = layers.filter { it.parent == null }
    fun childrenOf(groupId: Long): List<Layer> = layers.filter { it.parent == groupId }

    fun drawDocument(c: Canvas, live: Boolean, smooth: Boolean = true) {
        c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        drawNodes(c, topLevel(), live, smooth)
        c.restore()
    }

    private fun drawNodes(c: Canvas, nodes: List<Layer>, live: Boolean, smooth: Boolean) {
        val k = nodes.indexOfLast { it.adjust != null && it.visible }
        if (k < 0) {
            nodes.forEach { drawNode(c, it, live, smooth) }
            return
        }
        val below = nodes.subList(0, k)
        val adj = nodes[k]
        val spec = adj.adjust!!
        val mask = adj.mask?.takeIf { adj.maskEnabled }
        val exact = adj.opacity >= 0.999f && mask == null
        val w = width.toFloat(); val h = height.toFloat()
        if (!exact) drawNodes(c, below, live, smooth)
        val wrap = Paint().apply {
            alpha = (adj.opacity * 255).toInt().coerceIn(0, 255)
            if (!exact) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        c.saveLayer(0f, 0f, w, h, wrap)
        if (!spec.kind.lut) {
            c.saveLayer(0f, 0f, w, h, Paint().apply { colorFilter = ColorMatrixColorFilter(spec.matrix()) })
            drawNodes(c, below, live, smooth)
            c.restore()
        } else {
            c.drawBitmap(adjustedBelow(adj, spec, below, live, smooth), 0f, 0f, null)
        }
        if (mask != null) c.drawBitmap(mask, 0f, 0f, dstIn)
        c.restore()
        nodes.subList(k + 1, nodes.size).forEach { drawNode(c, it, live, smooth) }
    }

    private fun signature(nodes: List<Layer>): String = buildString {
        for (l in nodes) {
            append(l.id).append(':').append(System.identityHashCode(l.bitmap)).append(l.visible).append(l.opacity)
                .append(l.blend).append(l.fill).append(System.identityHashCode(l.mask)).append(l.maskEnabled)
                .append(l.style.hashCode()).append(l.adjust.hashCode())
            if (l.isGroup) append('[').append(signature(childrenOf(l.id))).append(']')
            append(';')
        }
    }

    private fun containsActive(nodes: List<Layer>): Boolean =
        nodes.any { it.id == activeLayerId || (it.isGroup && containsActive(childrenOf(it.id))) }

    private fun adjustedBelow(adj: Layer, spec: AdjSpec, below: List<Layer>, live: Boolean, smooth: Boolean): Bitmap {
        val liveEdit = live && containsActive(below) &&
            (strokeActive || moveMatrix != null || previewMatrix != null || filterPreview != null)
        val key = signature(below) + "|" + spec.hashCode()
        if (!liveEdit) lutCache[adj.id]?.let { (k, bmp) -> if (k == key) return bmp }
        val base = blankBitmap()
        drawNodes(Canvas(base), below, live, smooth)
        val out = spec.apply(base)
        base.recycle()
        if (!liveEdit) lutCache[adj.id] = key to out
        return out
    }

    private fun styled(l: Layer, style: LayerStyle): Bitmap {
        val key = Triple(l.bitmap, style, l.fill)
        styleCache[l.id]?.let { (k, bmp) -> if (k.first === key.first && k.second == style && k.third == l.fill) return bmp }
        val out = StyleRenderer.render(l.bitmap, style, l.fill)
        styleCache[l.id] = key to out
        return out
    }

    private fun drawNode(c: Canvas, l: Layer, live: Boolean, smooth: Boolean) {
        if (!l.visible || l.adjust != null) return
        val w = width.toFloat(); val h = height.toFloat()
        val mask = l.mask?.takeIf { l.maskEnabled }

        if (l.isGroup) {
            c.saveLayer(0f, 0f, w, h, layerPaint(l, smooth))
            drawNodes(c, childrenOf(l.id), live, smooth)
            if (mask != null) c.drawBitmap(mask, 0f, 0f, dstIn)
            c.restore()
            return
        }

        val isActive = live && l.id == activeLayerId
        val sb = strokeBitmap
        val stroking = isActive && strokeActive && sb != null
        val mm = if (isActive) moveMatrix else null
        val fp = if (isActive) filterPreview else null
        val pm = if (isActive) previewMatrix else null
        val style = l.style?.takeIf { it.any }
        val simple = !stroking && mm == null && fp == null && pm == null && style == null && mask == null

        if (simple) {
            c.drawBitmap(l.bitmap, 0f, 0f, layerPaint(l, smooth).apply {
                alpha = (l.opacity * l.fill * 255).toInt().coerceIn(0, 255)
            })
            return
        }

        val outer = layerPaint(l, smooth)
        if (pm != null) outer.colorFilter = ColorMatrixColorFilter(pm)
        c.saveLayer(0f, 0f, w, h, outer)
        val fillPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (l.fill * 255).toInt().coerceIn(0, 255) }
        when {
            mm != null -> c.drawBitmap(if (style != null) styled(l, style) else l.bitmap, mm, fillPaint)
            stroking && strokeKind == StrokeKind.Replace -> c.drawBitmap(sb!!, 0f, 0f, fillPaint)
            stroking && (strokeKind == StrokeKind.Spot || strokeKind == StrokeKind.Mask) ->
                c.drawBitmap(if (style != null) styled(l, style) else l.bitmap, 0f, 0f, if (style != null) null else fillPaint)
            stroking -> {
                c.saveLayer(0f, 0f, w, h, fillPaint)
                c.drawBitmap(l.bitmap, 0f, 0f, null)
                c.saveLayer(0f, 0f, w, h, strokeCompositePaint())
                c.drawBitmap(sb!!, 0f, 0f, null)
                val sel = selectionMask
                if (sel != null && selectionPath == null) c.drawBitmap(sel, 0f, 0f, dstIn)
                c.restore()
                c.restore()
            }
            fp != null -> c.drawBitmap(fp, 0f, 0f, fillPaint)
            style != null -> c.drawBitmap(styled(l, style), 0f, 0f, null)
            else -> c.drawBitmap(l.bitmap, 0f, 0f, fillPaint)
        }
        if (mask != null) c.drawBitmap(mask, 0f, 0f, dstIn)
        c.restore()
        if (stroking && (strokeKind == StrokeKind.Spot || strokeKind == StrokeKind.Mask)) {
            c.drawBitmap(sb!!, 0f, 0f, spotPreviewPaint)
        }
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
