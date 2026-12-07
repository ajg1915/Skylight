package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

/**
 * One layer of the picture. Layers are immutable: a stroke never paints into
 * an existing bitmap, it paints into a copy and swaps the copy in. That keeps
 * every older layer list valid as an undo snapshot.
 */
data class Layer(
    val id: Long,
    val name: String,
    val bitmap: Bitmap,
    val visible: Boolean = true,
    val opacity: Float = 1f,
)

enum class Tool { Brush, Eraser }

class EditorState(val width: Int, val height: Int, initial: List<Layer>, activeId: Long) {

    var layers by mutableStateOf(initial)
        private set
    var activeLayerId by mutableStateOf(activeId)

    var tool by mutableStateOf(Tool.Brush)
    var brushSize by mutableFloatStateOf(24f)      // in canvas pixels
    var brushSoftness by mutableFloatStateOf(0f)   // 0 = hard, 1 = very soft
    var brushColor by mutableIntStateOf(Color.WHITE)

    // View transform: screen = offset + rotate(rotation) * scale * canvasPoint
    var scale by mutableFloatStateOf(1f)
    var rotation by mutableFloatStateOf(0f)        // degrees
    var offset by mutableStateOf(Offset.Zero)

    private val undoStack = ArrayDeque<List<Layer>>()
    private val redoStack = ArrayDeque<List<Layer>>()
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    // ---- Live stroke ----
    /** While a finger is drawing, this bitmap stands in for the active layer. */
    var strokeBitmap: Bitmap? = null
        private set
    /** Bumped on every stroke segment so the canvas redraws. */
    var strokeTick by mutableIntStateOf(0)
        private set
    private var strokeCanvas: Canvas? = null
    private var lastPoint: Offset? = null
    private var lastPressure = 1f

    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1

    val activeLayer: Layer? get() = layers.firstOrNull { it.id == activeLayerId }

    // ---------------- Undo / redo ----------------

    private fun commit(newLayers: List<Layer>) {
        undoStack.addLast(layers)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        layers = newLayers
        refreshFlags()
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(layers)
        layers = prev
        fixActive()
        refreshFlags()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(layers)
        layers = next
        fixActive()
        refreshFlags()
    }

    private fun refreshFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    private fun fixActive() {
        if (layers.none { it.id == activeLayerId }) {
            activeLayerId = layers.lastOrNull()?.id ?: -1
        }
    }

    // ---------------- Layers ----------------
    // List order: index 0 is the bottom layer, last is the top.

    fun addLayer() {
        val id = nextId++
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val idx = layers.indexOfFirst { it.id == activeLayerId }.let { if (it < 0) layers.size else it + 1 }
        val list = layers.toMutableList()
        list.add(idx, Layer(id, "Layer ${layers.size + 1}", bmp))
        commit(list)
        activeLayerId = id
    }

    fun deleteLayer(id: Long) {
        if (layers.size <= 1) return
        val idx = layers.indexOfFirst { it.id == id }
        if (idx < 0) return
        val list = layers.toMutableList().apply { removeAt(idx) }
        commit(list)
        if (activeLayerId == id) activeLayerId = list[(idx - 1).coerceAtLeast(0)].id
    }

    fun duplicateLayer(id: Long) {
        val idx = layers.indexOfFirst { it.id == id }
        if (idx < 0) return
        val src = layers[idx]
        val copy = src.copy(
            id = nextId++,
            name = "${src.name} copy",
            bitmap = src.bitmap.copy(Bitmap.Config.ARGB_8888, true),
        )
        commit(layers.toMutableList().apply { add(idx + 1, copy) })
        activeLayerId = copy.id
    }

    /** Moves a layer up (toward the top) when [up] is true. */
    fun moveLayer(id: Long, up: Boolean) {
        val idx = layers.indexOfFirst { it.id == id }
        val target = if (up) idx + 1 else idx - 1
        if (idx < 0 || target !in layers.indices) return
        val list = layers.toMutableList()
        val tmp = list[idx]; list[idx] = list[target]; list[target] = tmp
        commit(list)
    }

    fun toggleVisible(id: Long) = updateLayer(id) { it.copy(visible = !it.visible) }

    /** Live opacity change while dragging the slider (no undo entry per step). */
    fun setOpacityLive(id: Long, value: Float) {
        layers = layers.map { if (it.id == id) it.copy(opacity = value) else it }
    }

    /** Records one undo entry for a whole opacity drag. */
    fun commitOpacity(id: Long, before: Float) {
        val now = layers
        val beforeList = now.map { if (it.id == id) it.copy(opacity = before) else it }
        undoStack.addLast(beforeList)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        refreshFlags()
    }

    private fun updateLayer(id: Long, change: (Layer) -> Layer) {
        commit(layers.map { if (it.id == id) change(it) else it })
    }

    // ---------------- Drawing ----------------

    fun beginStroke(p: Offset, pressure: Float) {
        val layer = activeLayer ?: return
        if (!layer.visible) return
        val bmp = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        strokeBitmap = bmp
        strokeCanvas = Canvas(bmp)
        lastPoint = p
        lastPressure = pressure
        // A tap should leave a dot.
        drawSegment(p, p, pressure, pressure)
    }

    fun continueStroke(p: Offset, pressure: Float) {
        val from = lastPoint ?: return
        if ((p - from).getDistance() < 0.5f) return
        drawSegment(from, p, lastPressure, pressure)
        lastPoint = p
        lastPressure = pressure
    }

    fun endStroke() {
        val bmp = strokeBitmap ?: return
        val id = activeLayerId
        strokeBitmap = null
        strokeCanvas = null
        lastPoint = null
        commit(layers.map { if (it.id == id) it.copy(bitmap = bmp) else it })
    }

    /** Throws the stroke away (e.g. a second finger came down to zoom). */
    fun cancelStroke() {
        strokeBitmap = null
        strokeCanvas = null
        lastPoint = null
        strokeTick++
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun drawSegment(a: Offset, b: Offset, pa: Float, pb: Float) {
        val canvas = strokeCanvas ?: return
        val pressure = ((pa + pb) / 2f).coerceIn(0.2f, 1.5f)
        val w = (brushSize * pressure).coerceAtLeast(1f)
        paint.strokeWidth = w
        if (tool == Tool.Eraser) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            paint.color = Color.BLACK
        } else {
            paint.xfermode = null
            paint.color = brushColor
        }
        paint.maskFilter = if (brushSoftness > 0.01f) {
            BlurMaskFilter((w / 2f * brushSoftness).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        } else null
        canvas.drawLine(a.x, a.y, b.x, b.y, paint)
        strokeTick++
    }

    // ---------------- View ----------------

    fun fitToScreen(viewW: Float, viewH: Float) {
        if (viewW <= 0f || viewH <= 0f) return
        val s = minOf(viewW / width, viewH / height) * 0.92f
        scale = s
        rotation = 0f
        offset = Offset((viewW - width * s) / 2f, (viewH - height * s) / 2f)
    }

    /** Screen point -> canvas pixel. */
    fun toCanvas(p: Offset): Offset {
        val d = p - offset
        val rad = Math.toRadians(-rotation.toDouble())
        val c = Math.cos(rad).toFloat()
        val s = Math.sin(rad).toFloat()
        return Offset((d.x * c - d.y * s) / scale, (d.x * s + d.y * c) / scale)
    }

    /** Canvas pixel -> screen point. */
    fun toScreen(p: Offset): Offset {
        val rad = Math.toRadians(rotation.toDouble())
        val c = Math.cos(rad).toFloat()
        val s = Math.sin(rad).toFloat()
        val x = p.x * scale
        val y = p.y * scale
        return offset + Offset(x * c - y * s, x * s + y * c)
    }

    /**
     * Two-finger move: keeps the canvas point that was under the old finger
     * midpoint under the new midpoint, while zooming and rotating.
     */
    fun applyTransform(prevCentroid: Offset, centroid: Offset, zoom: Float, rotateDeg: Float) {
        val anchor = toCanvas(prevCentroid)
        scale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        rotation = (rotation + rotateDeg) % 360f
        val screenOfAnchor = toScreen(anchor)
        offset += centroid - screenOfAnchor
    }

    /** Flattens all visible layers into one picture. */
    fun flatten(background: Int? = null): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (background != null) c.drawColor(background)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (layer in layers) {
            if (!layer.visible) continue
            p.alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
            c.drawBitmap(layer.bitmap, 0f, 0f, p)
        }
        return out
    }

    companion object {
        const val MAX_UNDO = 20
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 40f

        fun blank(width: Int, height: Int, bg: Int = Color.WHITE): EditorState {
            val base = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(bg) }
            val top = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            return EditorState(
                width, height,
                listOf(Layer(1, "Background", base), Layer(2, "Layer 1", top)),
                activeId = 2,
            ).also { it.brushColor = Color.BLACK }
        }

        fun fromImage(image: Bitmap): EditorState {
            val base = image.copy(Bitmap.Config.ARGB_8888, true)
            val top = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
            return EditorState(
                base.width, base.height,
                listOf(Layer(1, "Photo", base), Layer(2, "Layer 1", top)),
                activeId = 2,
            )
        }
    }
}
