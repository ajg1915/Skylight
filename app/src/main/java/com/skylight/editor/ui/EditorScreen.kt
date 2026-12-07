package com.skylight.editor.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.skylight.editor.EditorState
import com.skylight.editor.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.atan2

enum class Panel { None, Layers, Color }

@Composable
fun EditorScreen(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(Panel.None) }
    var showExport by remember { mutableStateOf(false) }
    var showLeave by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    BackHandler {
        if (panel != Panel.None) panel = Panel.None else showLeave = true
    }

    val checker = remember { checkerBrush() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0E))
    ) {
        // ---------------- Canvas ----------------
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged {
                    viewSize = it
                    if (!fitted && it.width > 0) {
                        state.fitToScreen(it.width.toFloat(), it.height.toFloat())
                        fitted = true
                    }
                }
                .pointerInput(state) { handleGestures(state) }
        ) {
            // Reading these makes the canvas redraw when they change.
            state.strokeTick
            val layers = state.layers
            val live = state.strokeBitmap
            val activeId = state.activeLayerId
            val docSize = Size(state.width.toFloat(), state.height.toFloat())
            val quality = if (state.scale > 2.5f) FilterQuality.None else FilterQuality.Low

            translate(state.offset.x, state.offset.y) {
                rotate(state.rotation, pivot = Offset.Zero) {
                    scale(state.scale, state.scale, pivot = Offset.Zero) {
                        drawRect(checker, size = docSize)
                        for (layer in layers) {
                            if (!layer.visible) continue
                            val bmp = if (layer.id == activeId && live != null) live else layer.bitmap
                            drawImage(
                                image = bmp.asImageBitmap(),
                                dstSize = IntSize(state.width, state.height),
                                dstOffset = IntOffset.Zero,
                                alpha = layer.opacity,
                                filterQuality = quality,
                            )
                        }
                        drawRect(
                            Color(0x33FFFFFF),
                            size = docSize,
                            style = Stroke(width = 1f / state.scale),
                        )
                    }
                }
            }
        }

        // ---------------- Top bar ----------------
        TopBar(
            state = state,
            panel = panel,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            onBack = { showLeave = true },
            onFit = { state.fitToScreen(viewSize.width.toFloat(), viewSize.height.toFloat()) },
            onLayers = { panel = if (panel == Panel.Layers) Panel.None else Panel.Layers },
            onExport = { showExport = true },
        )

        // ---------------- Side / bottom panels ----------------
        if (panel == Panel.Layers) {
            LayersPanel(
                state = state,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                onDismiss = { panel = Panel.None },
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            if (panel == Panel.Color) {
                ColorPanel(state = state)
            }
            ToolBar(
                state = state,
                colorOpen = panel == Panel.Color,
                onColor = { panel = if (panel == Panel.Color) Panel.None else Panel.Color },
            )
        }
    }

    if (showExport) {
        AlertDialog(
            onDismissRequest = { if (!exporting) showExport = false },
            title = { Text("Save to gallery") },
            text = { Text(if (exporting) "Saving…" else "PNG keeps transparency. JPG is smaller and has a white background.") },
            confirmButton = {
                TextButton(enabled = !exporting, onClick = {
                    exporting = true
                    scope.launch {
                        val ok = withContext(Dispatchers.Default) { ImageIO.export(context, state, ImageIO.Format.PNG) }
                        exporting = false; showExport = false
                        Toast.makeText(context, if (ok) "Saved to Pictures/Skylight" else "Save failed", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("PNG") }
            },
            dismissButton = {
                TextButton(enabled = !exporting, onClick = {
                    exporting = true
                    scope.launch {
                        val ok = withContext(Dispatchers.Default) { ImageIO.export(context, state, ImageIO.Format.JPG) }
                        exporting = false; showExport = false
                        Toast.makeText(context, if (ok) "Saved to Pictures/Skylight" else "Save failed", Toast.LENGTH_SHORT).show()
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
                TextButton(onClick = { showLeave = false; onClose() }) { Text("Leave", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = {
                TextButton(onClick = { showLeave = false }) { Text("Keep editing") }
            },
        )
    }
}

/**
 * One finger draws. Two fingers pinch-zoom, pan and rotate.
 * If a second finger lands mid-stroke, the stroke is thrown away.
 */
@OptIn(ExperimentalComposeUiApi::class)
private suspend fun PointerInputScope.handleGestures(state: EditorState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var transforming = false
        state.beginStroke(state.toCanvas(down.position), pressureOf(down))

        var pairIds: Pair<Long, Long>? = null
        var prevCentroid = Offset.Zero
        var prevDist = 0f
        var prevAngle = 0f

        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }.sortedBy { it.id.value }
            if (pressed.isEmpty()) {
                if (!transforming) state.endStroke()
                event.changes.forEach { it.consume() }
                break
            }

            if (pressed.size >= 2) {
                if (!transforming) {
                    state.cancelStroke()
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
                val p = pressureOf(ch)
                ch.historical.forEach { h -> state.continueStroke(state.toCanvas(h.position), p) }
                state.continueStroke(state.toCanvas(ch.position), p)
            } else {
                // Went from two fingers back to one: wait for a fresh pair.
                pairIds = null
            }
            event.changes.forEach { it.consume() }
        }
    }
}

/** Fingers report noisy pressure, so only a stylus gets pressure-sensitive width. */
private fun pressureOf(change: PointerInputChange): Float =
    if (change.type == PointerType.Stylus) change.pressure.coerceIn(0.1f, 1.5f) else 1f

private fun checkerBrush(): ShaderBrush {
    val cell = 16
    val bmp = android.graphics.Bitmap.createBitmap(cell * 2, cell * 2, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(0xFFFFFFFF.toInt())
    val p = android.graphics.Paint().apply { color = 0xFFD6D9DE.toInt() }
    c.drawRect(0f, 0f, cell.toFloat(), cell.toFloat(), p)
    c.drawRect(cell.toFloat(), cell.toFloat(), cell * 2f, cell * 2f, p)
    return ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}
