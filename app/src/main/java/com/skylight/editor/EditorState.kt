package com.skylight.editor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.atan2
import kotlin.math.hypot

enum class Tool(val label: String, val short: String) {
    Move("Move", "Move"),
    Marquee("Marquee", "Select"),
    Lasso("Lasso", "Lasso"),
    Wand("Magic Wand", "Wand"),
    Brush("Brush", "Brush"),
    Eraser("Eraser", "Eraser"),
    Bucket("Paint Bucket", "Fill"),
    Gradient("Gradient", "Gradient"),
    Text("Type", "Text"),
    Shape("Shape", "Shape"),
    Eyedropper("Eyedropper", "Picker"),
}

class EditorState(val width: Int, val height: Int, initial: List<Layer>, activeId: Long) {

    // ============ Document ============
    var layers by mutableStateOf(initial)
        private set
    var activeLayerId by mutableStateOf(activeId)
    val activeLayer: Layer? get() = layers.firstOrNull { it.id == activeLayerId }
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1

    // ============ Tools & options ============
    var tool by mutableStateOf(Tool.Brush)
    var fgColor by mutableIntStateOf(Color.BLACK)
    var bgColor by mutableIntStateOf(Color.WHITE)

    var brushSize by mutableFloatStateOf(24f)
    var brushSoftness by mutableFloatStateOf(0f)
    var brushOpacity by mutableFloatStateOf(1f)
    var bucketTolerance by mutableFloatStateOf(32f)
    var wandTolerance by mutableFloatStateOf(32f)
    var gradientType by mutableStateOf(ImageOps.GradientType.Linear)
    var gradientToTransparent by mutableStateOf(false)
    var shapeType by mutableStateOf(ImageOps.ShapeType.Rect)
    var shapeFill by mutableStateOf(true)
    var shapeStroke by mutableFloatStateOf(12f)

    // ============ View transform ============
    // screen = offset + rotate(rotation) * scale * canvasPoint
    var scale by mutableFloatStateOf(1f)
    var rotation by mutableFloatStateOf(0f)
    var offset by mutableStateOf(Offset.Zero)

    // ============ Undo ============
    private val undoStack = ArrayDeque<List<Layer>>()
    private val redoStack = ArrayDeque<List<Layer>>()
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    /** Bumped whenever something drawn on screen changes outside snapshot state. */
    var tick by mutableIntStateOf(0)
        private set
    private fun poke() { tick++ }

    // ============ Selection ============
    /** ALPHA_8 canvas-size mask. Null = no selection (everything editable). */
    var selectionMask: Bitmap? by mutableStateOf(null)
        private set
    /** Outline for marquee/lasso selections (also used to clip brush strokes). */
    var selectionPath: Path? by mutableStateOf(null)
        private set
    val hasSelection: Boolean get() = selectionMask != null

    // ============ Live previews (read by the renderer) ============
    var strokeBitmap: Bitmap? = null
        private set
    var strokeActive = false
        private set
    var strokeIsEraser = false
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
    // Undo / redo
    // ---------------------------------------------------------------

    private fun commit(newLayers: List<Layer>) {
        undoStack.addLast(layers)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        layers = newLayers
        refreshFlags()
        poke()
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(layers)
        layers = prev
        fixActive(); refreshFlags(); poke()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(layers)
        layers = next
        fixActive(); refreshFlags(); poke()
    }

    private fun refreshFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    private fun fixActive() {
        if (layers.none { it.id == activeLayerId }) activeLayerId = layers.lastOrNull()?.id ?: -1
    }

    private fun replaceLayer(id: Long, change: (Layer) -> Layer) {
        commit(layers.map { if (it.id == id) change(it) else it })
    }

    private fun blankBitmap() = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    // ---------------------------------------------------------------
    // Layers
    // ---------------------------------------------------------------

    private fun insertAboveActive(layer: Layer) {
        val idx = layers.indexOfFirst { it.id == activeLayerId }.let { if (it < 0) layers.size else it + 1 }
        commit(layers.toMutableList().apply { add(idx, layer) })
        activeLayerId = layer.id
    }

    fun addLayer(name: String = "Layer ${layers.size + 1}") {
        insertAboveActive(Layer(nextId++, name, blankBitmap()))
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
        val copy = src.copy(id = nextId++, name = "${src.name} copy", bitmap = src.bitmap.copy(Bitmap.Config.ARGB_8888, true))
        commit(layers.toMutableList().apply { add(idx + 1, copy) })
        activeLayerId = copy.id
    }

    fun moveLayer(id: Long, up: Boolean) {
        val idx = layers.indexOfFirst { it.id == id }
        val target = if (up) idx + 1 else idx - 1
        if (idx < 0 || target !in layers.indices) return
        val list = layers.toMutableList()
        val tmp = list[idx]; list[idx] = list[target]; list[target] = tmp
        commit(list)
    }

    fun toggleVisible(id: Long) = replaceLayer(id) { it.copy(visible = !it.visible) }
    fun toggleLocked(id: Long) = replaceLayer(id) { it.copy(locked = !it.locked) }
    fun setBlend(id: Long, blend: Blend) = replaceLayer(id) { it.copy(blend = blend) }
    fun rename(id: Long, name: String) = replaceLayer(id) { it.copy(name = name.ifBlank { it.name }) }

    fun setOpacityLive(id: Long, value: Float) {
        layers = layers.map { if (it.id == id) it.copy(opacity = value) else it }
        poke()
    }

    fun commitOpacity(id: Long, before: Float) {
        undoStack.addLast(layers.map { if (it.id == id) it.copy(opacity = before) else it })
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear(); refreshFlags()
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
        commit(list)
        activeLayerId = merged.id
    }

    fun flattenAll() {
        val flat = flatten(null)
        val layer = Layer(nextId++, "Background", flat)
        commit(listOf(layer))
        activeLayerId = layer.id
    }

    /** Places a picture as a new layer, fit to 70% of the canvas and centered. */
    fun placeImage(img: Bitmap, name: String = "Photo") {
        val s = minOf(width * 0.7f / img.width, height * 0.7f / img.height, 1f)
        val w = img.width * s
        val h = img.height * s
        val bmp = blankBitmap()
        val dst = RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        Canvas(bmp).drawBitmap(img, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        insertAboveActive(Layer(nextId++, name, bmp))
        tool = Tool.Move
    }

    fun addOverlay(kind: OverlayKind) {
        val bmp = kind.render(width, height)
        val layer = Layer(nextId++, kind.label, bmp, opacity = kind.opacity, blend = kind.blend)
        commit(layers + layer)
        activeLayerId = layer.id
    }

    // ---------------------------------------------------------------
    // Text layers
    // ---------------------------------------------------------------

    fun addText(spec: TextSpec) {
        val name = spec.text.lineSequence().first().take(24).ifBlank { "Text" }
        insertAboveActive(Layer(nextId++, name, TextRenderer.render(spec, width, height), text = spec))
    }

    fun updateText(id: Long, spec: TextSpec) {
        val name = spec.text.lineSequence().first().take(24).ifBlank { "Text" }
        replaceLayer(id) { it.copy(text = spec, name = name, bitmap = TextRenderer.render(spec, width, height)) }
    }

    /** The text layer under a canvas point, if the active layer is text and was tapped. */
    fun textLayerAt(p: Offset): Layer? {
        val l = activeLayer ?: return null
        val spec = l.text ?: return null
        return if (TextRenderer.bounds(spec).contains(p.x, p.y)) l else null
    }

    // ---------------------------------------------------------------
    // Brush & eraser
    // ---------------------------------------------------------------

    private var strokeCanvas: Canvas? = null
    private var lastPoint: Offset? = null
    private var lastPressure = 1f

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Returns false if the active layer can't be painted on. */
    fun beginStroke(p: Offset, pressure: Float, eraser: Boolean): Boolean {
        val layer = activeLayer ?: return false
        if (!layer.visible || layer.locked) return false
        if (layer.text != null) rasterize(layer.id)
        val sb = strokeBitmap?.takeIf { it.width == width && it.height == height } ?: blankBitmap()
        sb.eraseColor(Color.TRANSPARENT)
        strokeBitmap = sb
        strokeCanvas = Canvas(sb).also { c -> selectionPath?.let { c.clipPath(it) } }
        strokeIsEraser = eraser
        strokeActive = true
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
    }

    fun endStroke() {
        if (!strokeActive) return
        val layer = activeLayer
        val sb = strokeBitmap
        strokeActive = false
        strokeCanvas = null
        lastPoint = null
        if (layer == null || sb == null) { poke(); return }
        // Wand selections have no outline path, so clip with the mask here.
        val mask = selectionMask
        if (mask != null && selectionPath == null) {
            Canvas(sb).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        }
        val out = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(sb, 0f, 0f, strokeCompositePaint())
        commit(layers.map { if (it.id == layer.id) it.copy(bitmap = out) else it })
    }

    fun cancelStroke() {
        strokeActive = false
        strokeCanvas = null
        lastPoint = null
        poke()
    }

    fun strokeCompositePaint(): Paint = Paint().apply {
        alpha = (brushOpacity * 255).toInt().coerceIn(0, 255)
        if (strokeIsEraser) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    private fun segment(a: Offset, b: Offset, pa: Float, pb: Float) {
        val c = strokeCanvas ?: return
        val pressure = ((pa + pb) / 2f).coerceIn(0.15f, 1.5f)
        val w = (brushSize * pressure).coerceAtLeast(1f)
        strokePaint.strokeWidth = w
        strokePaint.color = if (strokeIsEraser) Color.BLACK else (fgColor or 0xFF000000.toInt())
        strokePaint.maskFilter = if (brushSoftness > 0.01f) {
            BlurMaskFilter((w / 2f * brushSoftness).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        } else null
        c.drawLine(a.x, a.y, b.x, b.y, strokePaint)
        poke()
    }

    fun rasterize(id: Long) {
        layers = layers.map { if (it.id == id) it.copy(text = null) else it }
    }

    // ---------------------------------------------------------------
    // Move / free transform
    // ---------------------------------------------------------------

    enum class MoveMode { Translate, Scale, Rotate }

    private var boundsCache: Pair<Bitmap, RectF?>? = null
    private var moveMode = MoveMode.Translate
    private var moveStart = Offset.Zero
    private var movePivot = Offset.Zero

    /** Box around the active layer's content (canvas coords), before any live move. */
    fun activeBounds(): RectF? {
        val l = activeLayer ?: return null
        l.text?.let { return TextRenderer.bounds(it) }
        val cached = boundsCache
        if (cached != null && cached.first === l.bitmap) return cached.second
        val b = ImageOps.contentBounds(l.bitmap)
        boundsCache = l.bitmap to b
        return b
    }

    /** Pivot for transforms: text center for text layers, box center otherwise. */
    private fun pivotFor(l: Layer, b: RectF): Offset =
        l.text?.let { Offset(it.x, it.y) } ?: Offset(b.centerX(), b.centerY())

    /** The 4 corners of the active layer's box, including the live move. */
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

    /** [handleRadius] is in canvas pixels. */
    fun beginMove(p: Offset, handleRadius: Float): Boolean {
        val l = activeLayer ?: return false
        if (l.locked || !l.visible) return false
        val b = activeBounds() ?: return false
        val corners = moveBoxCorners() ?: return false
        movePivot = pivotFor(l, b)
        val topMid = (corners[0] + corners[1]) / 2f
        val rotHandle = rotateHandle(corners)
        moveMode = when {
            (p - corners[2]).getDistance() < handleRadius -> MoveMode.Scale
            (p - rotHandle).getDistance() < handleRadius || (p - topMid).getDistance() < handleRadius * 0.6f -> MoveMode.Rotate
            else -> MoveMode.Translate
        }
        moveStart = p
        moveMatrix = Matrix()
        poke()
        return true
    }

    /** Point a little above the top edge, used as the rotate handle. */
    fun rotateHandle(corners: List<Offset>): Offset {
        val topMid = (corners[0] + corners[1]) / 2f
        val botMid = (corners[3] + corners[2]) / 2f
        val dir = topMid - botMid
        val len = dir.getDistance().coerceAtLeast(1f)
        val extra = maxOf(40f, len * 0.12f)
        return topMid + dir / len * extra
    }

    fun continueMove(p: Offset) {
        val m = Matrix()
        val c = movePivot
        when (moveMode) {
            MoveMode.Translate -> {
                val d = p - moveStart
                m.setTranslate(d.x, d.y)
            }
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
        val spec = l.text
        if (spec != null) {
            val pts = floatArrayOf(spec.x, spec.y)
            m.mapPoints(pts)
            val values = FloatArray(9).also { m.getValues(it) }
            val sx = values[Matrix.MSCALE_X]; val skY = values[Matrix.MSKEW_Y]
            val s = hypot(sx, skY)
            val r = Math.toDegrees(atan2(skY, sx).toDouble()).toFloat()
            updateText(l.id, spec.copy(x = pts[0], y = pts[1], scale = spec.scale * s, rotation = spec.rotation + r))
        } else {
            val out = blankBitmap()
            Canvas(out).drawBitmap(l.bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            replaceLayer(l.id) { it.copy(bitmap = out) }
        }
    }

    fun cancelMove() { moveMatrix = null; poke() }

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
            else -> {
                if ((b - a).getDistance() < 4f) null
                else Path().apply { addRect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y), Path.Direction.CW) }
            }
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

    /** Selection from a layer's pixels (like Ctrl-clicking a layer thumbnail). */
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
        replaceLayer(l.id) { it.copy(bitmap = ImageOps.clearWithMask(l.bitmap, m), text = null) }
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
        replaceLayer(l.id) { it.copy(bitmap = out, text = null) }
    }

    /** "Layer via Copy" (or via Cut when [cut] is true). */
    fun selectionToNewLayer(cut: Boolean) {
        val l = activeLayer ?: return
        val m = selectionMask ?: return
        val piece = ImageOps.cutWithMask(l.bitmap, m)
        val newLayer = Layer(nextId++, if (cut) "Cut" else "Copy", piece)
        val idx = layers.indexOfFirst { it.id == l.id }
        val list = layers.toMutableList()
        if (cut && !l.locked) list[idx] = l.copy(bitmap = ImageOps.clearWithMask(l.bitmap, m), text = null)
        list.add(idx + 1, newLayer)
        commit(list)
        activeLayerId = newLayer.id
        deselect()
    }

    // ---------------------------------------------------------------
    // Bucket, gradient, shapes, eyedropper
    // ---------------------------------------------------------------

    fun bucket(p: Offset) {
        val l = activeLayer ?: return
        if (l.locked || !l.visible) return
        val out = ImageOps.bucketFill(
            l.bitmap, p.x.toInt(), p.y.toInt(), fgColor or 0xFF000000.toInt(), bucketTolerance.toInt(), selectionMask,
        ) ?: return
        replaceLayer(l.id) { it.copy(bitmap = out, text = null) }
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
        replaceLayer(l.id) { it.copy(bitmap = out, text = null) }
    }

    fun endShape() {
        val a = dragStart; val b = dragEnd
        dragStart = null; dragEnd = null
        if (a == null || b == null || (b - a).getDistance() < 3f) { poke(); return }
        val bmp = blankBitmap()
        ImageOps.drawShape(Canvas(bmp), shapeType, a.x, a.y, b.x, b.y, shapeFill, fgColor or 0xFF000000.toInt(), shapeStroke)
        insertAboveActive(Layer(nextId++, shapeType.label, bmp))
    }

    fun pickColor(p: Offset) {
        val flat = flatten(Color.WHITE)
        ImageOps.pixelAt(flat, p.x.toInt(), p.y.toInt())?.let { fgColor = it or 0xFF000000.toInt() }
        flat.recycle()
    }

    // ---------------------------------------------------------------
    // Adjustments, looks, background removal
    // ---------------------------------------------------------------

    /** Applies a color matrix to the active layer (inside the selection, if any). */
    fun applyMatrix(m: ColorMatrix) {
        previewMatrix = null
        val l = activeLayer ?: return
        if (l.locked) return
        val adjusted = ImageOps.applyMatrix(l.bitmap, m)
        val mask = selectionMask
        val out = if (mask != null) ImageOps.blendThroughMask(l.bitmap, adjusted, mask).also { adjusted.recycle() } else adjusted
        replaceLayer(l.id) { it.copy(bitmap = out, text = null) }
    }

    fun replaceActiveBitmap(bmp: Bitmap) {
        val l = activeLayer ?: return
        val fitted = if (bmp.width == width && bmp.height == height) bmp
        else Bitmap.createScaledBitmap(bmp, width, height, true)
        replaceLayer(l.id) { it.copy(bitmap = fitted.copy(Bitmap.Config.ARGB_8888, true), text = null) }
    }

    // ---------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------

    fun layerPaint(l: Layer, filter: Boolean = true): Paint = Paint().apply {
        isFilterBitmap = filter
        alpha = (l.opacity * 255).toInt().coerceIn(0, 255)
        l.blend.mode?.let { blendMode = it }
    }

    /**
     * Draws the whole document onto [c] in canvas coordinates. Used both for the
     * screen (with live previews) and for export.
     */
    fun drawDocument(c: Canvas, live: Boolean, smooth: Boolean = true) {
        c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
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
                    c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), paint)
                    c.drawBitmap(l.bitmap, mm, Paint(Paint.FILTER_BITMAP_FLAG))
                    c.restore()
                }
                isActive && strokeActive && sb != null -> {
                    c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), paint)
                    c.drawBitmap(l.bitmap, 0f, 0f, null)
                    c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), strokeCompositePaint())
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

    fun fitToScreen(viewW: Float, viewH: Float, padTop: Float = 0f, padLeft: Float = 0f, padBottom: Float = 0f) {
        val aw = viewW - padLeft
        val ah = viewH - padTop - padBottom
        if (aw <= 0f || ah <= 0f) return
        val s = minOf(aw / width, ah / height) * 0.94f
        scale = s
        rotation = 0f
        offset = Offset(padLeft + (aw - width * s) / 2f, padTop + (ah - height * s) / 2f)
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
        const val MAX_UNDO = 20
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
