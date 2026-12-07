package com.skylight.editor.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.skylight.editor.BackgroundRemover
import com.skylight.editor.EditorState
import com.skylight.editor.ImageIO
import com.skylight.editor.ImageOps
import com.skylight.editor.TextRenderer
import com.skylight.editor.TextSpec
import com.skylight.editor.Tool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

private data class TextEdit(val spec: TextSpec, val layerId: Long?)

@Composable
fun EditorScreen(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var sheet by remember { mutableStateOf(Sheet.None) }
    var sheetTarget by remember { mutableStateOf(-1L) }
    var panel by remember { mutableStateOf(SidePanel.None) }
    var viewSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var showExport by remember { mutableStateOf(false) }
    var showLeave by remember { mutableStateOf(false) }
    var busyCount by remember { mutableIntStateOf(0) }
    var textEdit by remember { mutableStateOf<TextEdit?>(null) }
    var fitted by remember { mutableStateOf(false) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    val pending = state.message
    LaunchedEffect(pending) {
        if (pending != null) { toast(pending); state.message = null }
    }
    LaunchedEffect(state.refitRequest) {
        if (viewSize.width > 0) state.fitToScreen(viewSize.width.toFloat(), viewSize.height.toFloat())
    }

    /** Runs heavier work off the main thread with a spinner. */
    val busy: (suspend () -> Unit) -> Unit = { block ->
        scope.launch {
            busyCount++
            try {
                withContext(Dispatchers.Default) { block() }
            } catch (e: OutOfMemoryError) {
                toast("Not enough memory for that. Try a smaller image or fewer layers.")
            } catch (e: Exception) {
                toast("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busyCount--
            }
        }
    }

    val removeBackground: () -> Unit = {
        val layer = state.activeLayer
        if (layer == null || !layer.canPaint) {
            toast("Pick an unlocked pixel layer first")
        } else {
            scope.launch {
                busyCount++
                try {
                    when (val r = BackgroundRemover.cutout(layer.bitmap)) {
                        is BackgroundRemover.Result.Ok -> {
                            withContext(Dispatchers.Default) { state.replaceActiveBitmap(r.bitmap) }
                            toast("Background removed")
                        }
                        is BackgroundRemover.Result.Failed -> toast(r.message)
                    }
                } catch (e: Exception) {
                    toast("Background removal isn't available on this phone")
                } finally {
                    busyCount--
                }
            }
        }
    }

    val placePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) busy {
            val bmp = ImageIO.load(context, uri)
            if (bmp == null) withContext(Dispatchers.Main) { toast("Couldn't open that image") }
            else state.placeImage(bmp)
        }
    }

    BackHandler {
        when {
            sheet != Sheet.None -> { state.liveCommit("Edit"); state.cancelFilter(); sheet = Sheet.None }
            panel != SidePanel.None -> panel = SidePanel.None
            else -> showLeave = true
        }
    }

    val checker = remember { checkerBrush() }
    val handlePx = with(density) { 24.dp.toPx() }

    val onTap = rememberUpdatedState { p: Offset ->
        when (state.tool) {
            Tool.Wand -> busy { state.magicWand(p) }
            Tool.Bucket -> busy { state.bucket(p) }
            Tool.MagicEraser -> busy { state.magicErase(p) }
            Tool.Pen -> state.penTap(p, handlePx * 1.2f / state.scale)
            Tool.Eyedropper -> busy { state.pickColor(p) }
            Tool.Text -> {
                val hit = state.layers.lastOrNull { l ->
                    val t = l.text
                    l.visible && t != null && TextRenderer.bounds(t).contains(p.x, p.y)
                }
                val hitSpec = hit?.text
                textEdit = if (hit != null && hitSpec != null) {
                    state.activeLayerId = hit.id
                    TextEdit(hitSpec, hit.id)
                } else {
                    TextEdit(
                        TextSpec(
                            text = "",
                            size = (min(state.width, state.height) * 0.09f).coerceAtLeast(24f),
                            color = state.fgColor or 0xFF000000.toInt(),
                            x = p.x, y = p.y,
                        ),
                        null,
                    )
                }
            }
            else -> Unit
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(SkyColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBar(
            state = state,
            sheet = sheet,
            panel = panel,
            onBack = { showLeave = true },
            onPlace = { placePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onSheet = { s -> state.liveCommit("Edit"); sheet = if (sheet == s) Sheet.None else s },
            onPanel = { p -> panel = if (panel == p) SidePanel.None else p },
            onSave = { showExport = true },
        )
        OptionsBar(state, busy)
        Row(Modifier.weight(1f).fillMaxWidth()) {
            ToolRail(state) { fg -> sheet = if (fg) Sheet.ColorFg else Sheet.ColorBg }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(SkyColors.Workspace)
                    .clipToBounds()
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged {
                            viewSize = it
                            if (!fitted && it.width > 0 && it.height > 0) {
                                state.fitToScreen(it.width.toFloat(), it.height.toFloat())
                                fitted = true
                            }
                        }
                        .pointerInput(state) { handleGestures(state, handlePx) { onTap.value(it) } }
                ) {
                    drawWorkspace(state, checker)
                }

                if (panel == SidePanel.History) {
                    HistoryPanel(state, Modifier.align(Alignment.TopEnd)) { panel = SidePanel.None }
                }
                if (panel == SidePanel.Library) {
                    LibraryPanel(
                        state = state,
                        modifier = Modifier.align(Alignment.TopEnd),
                        busy = busy,
                        onNewText = { spec -> textEdit = TextEdit(spec, null) },
                        onClose = { panel = SidePanel.None },
                    )
                }
                if (panel == SidePanel.Layers) {
                    LayersPanel(
                        state = state,
                        modifier = Modifier.align(Alignment.TopEnd),
                        busy = busy,
                        onRemoveBackground = removeBackground,
                        onEditText = { l -> l.text?.let { textEdit = TextEdit(it, l.id) } },
                        onStyle = { id -> state.liveCommit("Edit"); sheetTarget = id; sheet = Sheet.Style },
                        onAdjustProps = { id -> state.liveCommit("Edit"); sheetTarget = id; sheet = Sheet.AdjustProps },
                        onAddAdjustment = { state.liveCommit("Edit"); sheet = Sheet.Adjust },
                        onClose = { panel = SidePanel.None },
                    )
                }

                Box(Modifier.align(Alignment.BottomCenter)) {
                    when (sheet) {
                        Sheet.Adjust -> AdjustmentsSheet(
                            state, removeBackground,
                            onPicked = { id -> sheetTarget = id; sheet = Sheet.AdjustProps },
                        ) { sheet = Sheet.None }
                        Sheet.AdjustProps -> AdjustPropertiesSheet(state, sheetTarget) { sheet = Sheet.None }
                        Sheet.Style -> StyleSheet(state, sheetTarget) { sheet = Sheet.None }
                        Sheet.Filters -> FiltersSheet(state, busy) { sheet = Sheet.None }
                        Sheet.Looks -> LooksSheet(state, busy) { sheet = Sheet.None }
                        Sheet.Overlays -> OverlaysSheet(state, busy) { sheet = Sheet.None }
                        Sheet.ColorFg -> ColorSheet(state, foreground = true) { sheet = Sheet.None }
                        Sheet.ColorBg -> ColorSheet(state, foreground = false) { sheet = Sheet.None }
                        Sheet.None -> Unit
                    }
                }

                if (busyCount > 0) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = SkyColors.Accent)
                }
            }
        }
    }

    textEdit?.let { edit ->
        TextDialog(
            initial = edit.spec,
            isNew = edit.layerId == null,
            onDismiss = { textEdit = null },
            onDone = { spec ->
                val id = edit.layerId
                textEdit = null
                busy { if (id == null) state.addText(spec) else state.updateText(id, spec) }
            },
        )
    }

    if (showExport) {
        AlertDialog(
            onDismissRequest = { showExport = false },
            title = { Text("Save to gallery") },
            text = { Text("PNG keeps transparency. JPG is smaller and has a white background.") },
            confirmButton = {
                TextButton(onClick = {
                    showExport = false
                    busy {
                        val ok = ImageIO.export(context, state, ImageIO.Format.PNG)
                        withContext(Dispatchers.Main) { toast(if (ok) "Saved to Pictures/Skylight" else "Save failed") }
                    }
                }) { Text("PNG") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showExport = false
                    busy {
                        val ok = ImageIO.export(context, state, ImageIO.Format.JPG)
                        withContext(Dispatchers.Main) { toast(if (ok) "Saved to Pictures/Skylight" else "Save failed") }
                    }
                }) { Text("JPG") }
            },
        )
    }

    if (showLeave) {
        AlertDialog(
            onDismissRequest = { showLeave = false },
            title = { Text("Leave this canvas?") },
            text = { Text("Anything you haven't saved to the gallery will be lost.") },
            confirmButton = {
                TextButton(onClick = { showLeave = false; onClose() }) { Text("Leave", color = SkyColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { showLeave = false }) { Text("Keep editing") } },
        )
    }
}

// =====================================================================
// Drawing
// =====================================================================

private fun DrawScope.drawWorkspace(state: EditorState, checker: ShaderBrush) {
    // Reading state here makes the canvas redraw when it changes.
    state.tick
    state.layers
    state.previewMatrix
    state.filterPreview
    state.channelView
    val selMask = state.selectionMask
    val selPath = state.selectionPath
    val tool = state.tool
    val s = state.scale
    val docSize = Size(state.width.toFloat(), state.height.toFloat())
    val hair = 1.5f / s

    withTransform({
        translate(state.offset.x, state.offset.y)
        rotate(state.rotation, pivot = Offset.Zero)
        scale(s, s, pivot = Offset.Zero)
    }) {
        drawRect(checker, size = docSize)
        drawIntoCanvas {
            val nc = it.nativeCanvas
            val cm = state.channelMatrix()
            if (cm != null) {
                nc.saveLayer(0f, 0f, docSize.width, docSize.height, android.graphics.Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(cm)
                })
            }
            state.drawDocument(nc, live = true, smooth = s < 2.5f)
            if (cm != null) nc.restore()
        }
        drawRect(Color(0x40FFFFFF), size = docSize, style = Stroke(width = hair))

        // Selection
        if (selMask != null && selPath == null) {
            drawImage(selMask.asImageBitmap(), colorFilter = ColorFilter.tint(SkyColors.Accent.copy(alpha = 0.3f)))
        }
        selPath?.let { antsPath(it.asComposePath(), s) }
        state.lassoPath?.let { antsPath(it.asComposePath(), s) }

        val a = state.dragStart
        val b = state.dragEnd
        if (a != null && b != null) {
            when (tool) {
                Tool.Marquee -> antsPath(
                    Path().apply { addRect(Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))) },
                    s,
                )
                Tool.Gradient -> {
                    drawLine(Color.Black, a, b, strokeWidth = 4f / s)
                    drawLine(Color.White, a, b, strokeWidth = 2f / s)
                    drawCircle(Color.White, 7f / s, a)
                    drawCircle(SkyColors.Accent, 7f / s, b)
                }
                Tool.Shape -> drawIntoCanvas {
                    ImageOps.drawShape(
                        it.nativeCanvas, state.shapeType, a.x, a.y, b.x, b.y,
                        state.shapeFill, state.fgColor or 0xFF000000.toInt(), state.shapeStroke,
                    )
                }
                else -> Unit
            }
        }

        // Pen work path
        val pen = state.penPoints
        if (pen.isNotEmpty()) {
            val path = Path().apply {
                moveTo(pen[0].x, pen[0].y)
                pen.drop(1).forEach { lineTo(it.x, it.y) }
                if (state.penClosed) close()
            }
            drawPath(path, Color.Black, style = Stroke(width = 3f / s))
            drawPath(path, SkyColors.Accent, style = Stroke(width = 1.5f / s))
            pen.forEachIndexed { i, p ->
                drawRect(
                    if (i == 0) SkyColors.Accent else Color.White,
                    topLeft = p - Offset(5f / s, 5f / s),
                    size = Size(10f / s, 10f / s),
                )
                drawRect(Color.Black, topLeft = p - Offset(5f / s, 5f / s), size = Size(10f / s, 10f / s), style = Stroke(1f / s))
            }
        }

        // Crop box
        if (tool == Tool.Crop) {
            state.cropRect?.let { r -> drawCropOverlay(r, docSize, s) }
        }

        // Clone / heal source crosshair
        if (tool == Tool.Clone || tool == Tool.Heal) {
            (state.liveSource ?: state.cloneSource)?.let { c ->
                val arm = 14f / s
                drawCircle(Color.Black, state.brushSize / 2f, c, style = Stroke(3f / s))
                drawCircle(Color.White, state.brushSize / 2f, c, style = Stroke(1.5f / s))
                drawLine(Color.White, c - Offset(arm, 0f), c + Offset(arm, 0f), strokeWidth = 2f / s)
                drawLine(Color.White, c - Offset(0f, arm), c + Offset(0f, arm), strokeWidth = 2f / s)
            }
        }

        // Free-transform box for the Move tool
        if (tool == Tool.Move) {
            state.moveBoxCorners()?.let { c ->
                val box = Path().apply {
                    moveTo(c[0].x, c[0].y); lineTo(c[1].x, c[1].y); lineTo(c[2].x, c[2].y); lineTo(c[3].x, c[3].y); close()
                }
                drawPath(box, Color.Black, style = Stroke(width = 3f / s))
                drawPath(box, SkyColors.Accent, style = Stroke(width = hair))
                c.forEach { p ->
                    drawCircle(Color.White, 5f / s, p)
                    drawCircle(SkyColors.Accent, 5f / s, p, style = Stroke(hair))
                }
                // Scale handle (bottom-right) and rotate handle (above top edge)
                drawCircle(SkyColors.Accent, 11f / s, c[2])
                drawCircle(Color.White, 11f / s, c[2], style = Stroke(2f / s))
                val rot = state.rotateHandle(c)
                val topMid = (c[0] + c[1]) / 2f
                drawLine(SkyColors.Accent, topMid, rot, strokeWidth = hair)
                drawCircle(Color.White, 11f / s, rot)
                drawCircle(SkyColors.Accent, 11f / s, rot, style = Stroke(2f / s))
            }
        }
    }
}

private fun DrawScope.drawCropOverlay(r: Rect, doc: Size, s: Float) {
    val shade = Color(0x99000000)
    drawRect(shade, Offset.Zero, Size(doc.width, r.top))
    drawRect(shade, Offset(0f, r.bottom), Size(doc.width, doc.height - r.bottom))
    drawRect(shade, Offset(0f, r.top), Size(r.left, r.height))
    drawRect(shade, Offset(r.right, r.top), Size(doc.width - r.right, r.height))
    // rule of thirds
    for (i in 1..2) {
        val x = r.left + r.width * i / 3f
        val y = r.top + r.height * i / 3f
        drawLine(Color(0x88FFFFFF), Offset(x, r.top), Offset(x, r.bottom), strokeWidth = 1f / s)
        drawLine(Color(0x88FFFFFF), Offset(r.left, y), Offset(r.right, y), strokeWidth = 1f / s)
    }
    drawRect(Color.White, r.topLeft, r.size, style = Stroke(2f / s))
    val len = 22f / s
    val th = 5f / s
    listOf(
        r.topLeft to Offset(1f, 1f), r.topRight to Offset(-1f, 1f),
        r.bottomRight to Offset(-1f, -1f), r.bottomLeft to Offset(1f, -1f),
    ).forEach { (c, d) ->
        drawLine(Color.White, c, c + Offset(d.x * len, 0f), strokeWidth = th)
        drawLine(Color.White, c, c + Offset(0f, d.y * len), strokeWidth = th)
    }
}

private fun DrawScope.antsPath(path: Path, s: Float) {
    drawPath(path, Color.Black, style = Stroke(width = 2f / s))
    drawPath(
        path, Color.White,
        style = Stroke(width = 2f / s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f / s, 6f / s))),
    )
}

private fun checkerBrush(): ShaderBrush {
    val cell = 16
    val bmp = android.graphics.Bitmap.createBitmap(cell * 2, cell * 2, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(0xFFFFFFFF.toInt())
    val p = android.graphics.Paint().apply { color = 0xFFD0D0D0.toInt() }
    c.drawRect(0f, 0f, cell.toFloat(), cell.toFloat(), p)
    c.drawRect(cell.toFloat(), cell.toFloat(), cell * 2f, cell * 2f, p)
    return ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// =====================================================================
// Gestures
// =====================================================================

/**
 * One finger uses the current tool. Two fingers always pinch-zoom, pan and
 * rotate the view (and cancel whatever the first finger had started).
 * Tap tools (wand, bucket, eyedropper, text) fire on a clean tap.
 */
@OptIn(ExperimentalComposeUiApi::class)
private suspend fun PointerInputScope.handleGestures(
    state: EditorState,
    handlePx: Float,
    onTap: (Offset) -> Unit,
) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tool = state.tool
        val start = state.toCanvas(down.position)
        val started = when {
            tool.isBrushLike -> state.beginStroke(start, pressureOf(down))
            tool == Tool.Crop -> state.beginCrop(start, handlePx * 1.4f / state.scale)
            else -> when (tool) {
            Tool.Move -> state.beginMove(start, handlePx / state.scale)
            Tool.Marquee, Tool.Lasso -> { state.beginSelectDrag(start); true }
            Tool.Gradient, Tool.Shape -> { state.beginDrag(start); true }
            else -> false
            }
        }

        fun cancel() {
            if (!started) return
            if (tool.isBrushLike) { state.cancelStroke(); return }
            when (tool) {
                Tool.Crop -> state.endCrop()
                Tool.Move -> state.cancelMove()
                Tool.Marquee, Tool.Lasso -> state.cancelSelectDrag()
                Tool.Gradient, Tool.Shape -> state.cancelDrag()
                else -> Unit
            }
        }

        fun finish() {
            if (!started) return
            if (tool.isBrushLike) { state.endStroke(); return }
            when (tool) {
                Tool.Crop -> state.endCrop()
                Tool.Move -> state.endMove()
                Tool.Marquee, Tool.Lasso -> state.endSelectDrag()
                Tool.Gradient -> state.endGradient()
                Tool.Shape -> state.endShape()
                else -> Unit
            }
        }

        var transforming = false
        var maxTravel = 0f
        var pairIds: Pair<Long, Long>? = null
        var prevCentroid = Offset.Zero
        var prevDist = 0f
        var prevAngle = 0f

        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }.sortedBy { it.id.value }
            if (pressed.isEmpty()) {
                if (!transforming) {
                    finish()
                    if (!started && maxTravel < slop) onTap(start)
                }
                event.changes.forEach { it.consume() }
                break
            }

            if (pressed.size >= 2) {
                if (!transforming) {
                    cancel()
                    transforming = true
                }
                val a = pressed[0]
                val b = pressed[1]
                val ids = a.id.value to b.id.value
                val centroid = (a.position + b.position) / 2f
                val dist = (a.position - b.position).getDistance()
                val angle = Math.toDegrees(
                    atan2((b.position.y - a.position.y).toDouble(), (b.position.x - a.position.x).toDouble())
                ).toFloat()
                if (pairIds == ids && prevDist > 0f) {
                    var dAngle = angle - prevAngle
                    if (dAngle > 180f) dAngle -= 360f
                    if (dAngle < -180f) dAngle += 360f
                    state.applyTransform(prevCentroid, centroid, dist / prevDist, dAngle)
                }
                pairIds = ids
                prevCentroid = centroid
                prevDist = dist
                prevAngle = angle
            } else if (!transforming) {
                val ch = pressed[0]
                maxTravel = max(maxTravel, (ch.position - down.position).getDistance())
                if (started) {
                    if (tool.isBrushLike) {
                        val pr = pressureOf(ch)
                        ch.historical.forEach { h -> state.continueStroke(state.toCanvas(h.position), pr) }
                        state.continueStroke(state.toCanvas(ch.position), pr)
                    } else when (tool) {
                        Tool.Crop -> state.continueCrop(state.toCanvas(ch.position))
                        Tool.Move -> state.continueMove(state.toCanvas(ch.position))
                        Tool.Lasso -> {
                            ch.historical.forEach { h -> state.continueSelectDrag(state.toCanvas(h.position)) }
                            state.continueSelectDrag(state.toCanvas(ch.position))
                        }
                        Tool.Marquee -> state.continueSelectDrag(state.toCanvas(ch.position))
                        Tool.Gradient, Tool.Shape -> state.continueDrag(state.toCanvas(ch.position))
                        else -> Unit
                    }
                }
            } else {
                pairIds = null
            }
            event.changes.forEach { it.consume() }
        }
    }
}

/** Fingers report noisy pressure, so only a stylus gets pressure-sensitive width. */
private fun pressureOf(change: PointerInputChange): Float =
    if (change.type == PointerType.Stylus) change.pressure.coerceIn(0.1f, 1.5f) else 1f
