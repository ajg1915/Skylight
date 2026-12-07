package com.skylight.editor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.AdjKind
import com.skylight.editor.AdjSpec
import com.skylight.editor.ColorRange
import com.skylight.editor.EditorState
import com.skylight.editor.params
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.BlurLinear
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.Exposure
import androidx.compose.material.icons.outlined.FilterBAndW
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Tonality
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Colorize

@Suppress("DEPRECATION")
fun adjIcon(k: AdjKind): ImageVector = when (k) {
    AdjKind.BrightnessContrast -> Icons.Outlined.BrightnessMedium
    AdjKind.Levels -> Icons.Outlined.BarChart
    AdjKind.Curves -> Icons.Outlined.ShowChart
    AdjKind.Exposure -> Icons.Outlined.Exposure
    AdjKind.Vibrance -> Icons.Outlined.Tonality
    AdjKind.HueSaturation -> Icons.Outlined.Palette
    AdjKind.ColorBalance -> Icons.Outlined.Tune
    AdjKind.BlackWhite -> Icons.Outlined.FilterBAndW
    AdjKind.PhotoFilter -> Icons.Outlined.PhotoFilter
    AdjKind.ChannelMixer -> Icons.Outlined.CallSplit
    AdjKind.Invert -> Icons.Outlined.InvertColors
    AdjKind.Posterize -> Icons.Outlined.BlurLinear
    AdjKind.Threshold -> Icons.Outlined.Contrast
    AdjKind.GradientMap -> Icons.Outlined.Gradient
    AdjKind.SelectiveColor -> Icons.Outlined.Colorize
}

/** "Add an adjustment" grid, like Photoshop's Adjustments panel. */
@Composable
fun AdjustmentsSheet(state: EditorState, onRemoveBackground: () -> Unit, onPicked: (Long) -> Unit, onClose: () -> Unit) {
    SheetContainer {
        SheetTitle("Adjustments") { BarIcon(Icons.Outlined.Close, "Close", size = 32.dp, onClick = onClose) }
        Text(
            "Each adjustment goes on its own layer, so you can change it, mask it or turn it off any time.",
            color = SkyColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 8.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.heightIn(max = 260.dp),
        ) {
            items(AdjKind.entries) { k ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SkyColors.PanelHigh)
                        .clickable { onPicked(state.addAdjustment(k)) }
                        .padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(adjIcon(k), k.label, tint = SkyColors.Text, modifier = Modifier.size(22.dp))
                    Text(k.label, color = SkyColors.Muted, fontSize = 9.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row { Chip("Remove background", icon = Icons.Outlined.ContentCut, onClick = onRemoveBackground) }
    }
}

/** Properties for the selected adjustment layer. Changes are live; Done saves one history step. */
@Composable
fun AdjustPropertiesSheet(state: EditorState, layerId: Long, onClose: () -> Unit) {
    val layer = state.layers.firstOrNull { it.id == layerId }
    val spec = layer?.adjust
    if (layer == null || spec == null) { LaunchedEffect(Unit) { onClose() }; return }

    fun set(s: AdjSpec) = state.updateAdjustLive(layerId, s)
    fun done() { state.liveCommit(spec.kind.label); onClose() }

    SheetContainer {
        SheetTitle(spec.kind.label) {
            Icon(adjIcon(spec.kind), null, tint = SkyColors.Accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
            when (spec.kind) {
                AdjKind.Curves -> CurveEditor(spec.points) { set(spec.copy(points = it)) }
                AdjKind.GradientMap -> {
                    Text("Shadows → Highlights", color = SkyColors.Muted, fontSize = 12.sp)
                    Box(
                        Modifier.fillMaxWidth().height(22.dp).padding(vertical = 4.dp).clip(RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(spec.colors.map { Color(it) }))
                    )
                    var editing by remember { mutableStateOf(0) }
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Chip("Shadow color", selected = editing == 0) { editing = 0 }
                        Chip("Highlight color", selected = editing == 1) { editing = 1 }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        GradientPresets.forEach { (a, b) ->
                            Box(
                                Modifier.padding(end = 6.dp).size(width = 52.dp, height = 24.dp).clip(RoundedCornerShape(4.dp))
                                    .background(Brush.horizontalGradient(listOf(Color(a), Color(b))))
                                    .clickable { set(spec.copy(colors = listOf(a, b))) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    ColorPanel(spec.colors.getOrElse(editing) { 0 }) { c ->
                        val list = spec.colors.toMutableList().apply { while (size < 2) add(android.graphics.Color.WHITE); set(editing, c) }
                        set(spec.copy(colors = list))
                    }
                }
                AdjKind.PhotoFilter -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
                        PhotoFilters.forEach { (name, c) ->
                            Chip(name, selected = spec.colors.firstOrNull() == c) { set(spec.copy(colors = listOf(c))) }
                        }
                    }
                }
                AdjKind.SelectiveColor -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
                        ColorRange.entries.forEach { r -> Chip(r.label, selected = spec.range == r) { set(spec.copy(range = r)) } }
                    }
                }
                AdjKind.Invert -> Text("Invert has no settings. Lower the layer's opacity to soften it.", color = SkyColors.Muted, fontSize = 12.sp)
                else -> Unit
            }
            spec.kind.params().forEach { prm ->
                val v = spec[prm.key]
                RowSlider(prm.label, if (prm.decimals > 0) "%.${prm.decimals}f".format(v) else v.roundToInt().toString(), v, prm.min..prm.max) {
                    set(spec.with(prm.key, it))
                }
            }
            if (spec.kind == AdjKind.PhotoFilter) {
                ColorPanel(spec.colors.firstOrNull() ?: 0) { set(spec.copy(colors = listOf(it))) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { set(AdjSpec(spec.kind)) }) { Text("Reset", color = SkyColors.Muted) }
            TextButton(onClick = { state.liveCommit(spec.kind.label); state.deleteLayer(layerId); onClose() }) {
                Icon(Icons.Outlined.Delete, null, tint = SkyColors.Danger, modifier = Modifier.size(16.dp))
                Text(" Delete", color = SkyColors.Danger)
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { done() }, colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Accent)) { Text("Done") }
        }
    }
}

private val GradientPresets = listOf(
    0xFF000000.toInt() to 0xFFFFFFFF.toInt(),
    0xFF1B1464.toInt() to 0xFFFFB703.toInt(),
    0xFF3A0CA3.toInt() to 0xFFF72585.toInt(),
    0xFF002D72.toInt() to 0xFFFF5910.toInt(),
    0xFF2D1B0E.toInt() to 0xFFF4E1C1.toInt(),
    0xFF003049.toInt() to 0xFF8ECAE6.toInt(),
)

private val PhotoFilters = listOf(
    "Warming (85)" to 0xFFEC8A00.toInt(),
    "Warming (LBA)" to 0xFFFA9600.toInt(),
    "Cooling (80)" to 0xFF006DFF.toInt(),
    "Cooling (LBB)" to 0xFF005DFF.toInt(),
    "Red" to 0xFFEA1A1A.toInt(),
    "Orange" to 0xFFF38417.toInt(),
    "Yellow" to 0xFFF9E31C.toInt(),
    "Green" to 0xFF19C919.toInt(),
    "Cyan" to 0xFF1DCBEA.toInt(),
    "Blue" to 0xFF1D35EA.toInt(),
    "Violet" to 0xFF9B1DEA.toInt(),
    "Magenta" to 0xFFE31CA2.toInt(),
    "Sepia" to 0xFFAC7A33.toInt(),
)

/** Drag points to bend the curve. Tap empty space to add a point; double-tap a point to remove it. */
@Composable
private fun CurveEditor(points: List<Pair<Float, Float>>, onChange: (List<Pair<Float, Float>>) -> Unit) {
    var dragIndex by remember { mutableStateOf(-1) }
    val pts = points.sortedBy { it.first }
    val latest = rememberUpdatedState(pts)
    val emit = rememberUpdatedState(onChange)
    Text("Drag the dots. Tap to add a dot, double-tap a dot to remove it.", color = SkyColors.Muted, fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.4f)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1A1A1A))
            .pointerInput(Unit) {
                fun toCurve(o: Offset) = (o.x / size.width * 255f).coerceIn(0f, 255f) to ((1f - o.y / size.height) * 255f).coerceIn(0f, 255f)
                fun nearest(o: Offset): Int {
                    val pts = latest.value
                    val c = toCurve(o)
                    val i = pts.indices.minByOrNull { j -> kotlin.math.hypot(pts[j].first - c.first, pts[j].second - c.second) } ?: -1
                    return if (i >= 0 && kotlin.math.hypot(pts[i].first - c.first, pts[i].second - c.second) < 22f) i else -1
                }
                detectTapGestures(
                    onTap = { o -> if (nearest(o) < 0) emit.value((latest.value + toCurve(o)).sortedBy { it.first }) },
                    onDoubleTap = { o ->
                        val pts = latest.value
                        val i = nearest(o)
                        if (i > 0 && i < pts.size - 1) emit.value(pts.filterIndexed { j, _ -> j != i })
                    },
                )
            }
            .pointerInput(Unit) {
                fun toCurve(o: Offset) = (o.x / size.width * 255f).coerceIn(0f, 255f) to ((1f - o.y / size.height) * 255f).coerceIn(0f, 255f)
                var working = latest.value
                detectDragGestures(
                    onDragStart = { o ->
                        val pts = latest.value
                        val c = toCurve(o)
                        working = pts
                        dragIndex = pts.indices.minByOrNull { j -> kotlin.math.hypot(pts[j].first - c.first, pts[j].second - c.second) } ?: -1
                    },
                    onDragEnd = { dragIndex = -1 },
                ) { change, _ ->
                    val i = dragIndex
                    if (i < 0) return@detectDragGestures
                    var (x, y) = toCurve(change.position)
                    // Keep the end points at the edges and the order intact.
                    x = when (i) {
                        0 -> x.coerceAtMost(working.getOrNull(1)?.first?.minus(1f) ?: 255f)
                        working.size - 1 -> x.coerceAtLeast(working[i - 1].first + 1f)
                        else -> x.coerceIn(working[i - 1].first + 1f, working[i + 1].first - 1f)
                    }
                    working = working.toMutableList().apply { set(i, x to y) }
                    emit.value(working)
                }
            }
    ) {
        // grid
        for (k in 1..3) {
            val gx = size.width * k / 4f; val gy = size.height * k / 4f
            drawLine(Color(0x33FFFFFF), Offset(gx, 0f), Offset(gx, size.height))
            drawLine(Color(0x33FFFFFF), Offset(0f, gy), Offset(size.width, gy))
        }
        drawLine(Color(0x22FFFFFF), Offset(0f, size.height), Offset(size.width, 0f))
        val lut = AdjSpec.curveLut(pts)
        val path = Path()
        for (v in 0..255) {
            val x = v / 255f * size.width
            val y = (1f - lut[v] / 255f) * size.height
            if (v == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Color.White, style = Stroke(2.dp.toPx()))
        pts.forEachIndexed { i, (px, py) ->
            val c = Offset(px / 255f * size.width, (1f - py / 255f) * size.height)
            drawCircle(if (i == dragIndex) SkyColors.Accent else Color.White, 6.dp.toPx(), c)
            drawCircle(Color.Black, 6.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        }
    }
    Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState())) {
        Chip("Linear") { onChange(listOf(0f to 0f, 255f to 255f)) }
        Chip("S-curve (contrast)") { onChange(listOf(0f to 0f, 64f to 48f, 192f to 210f, 255f to 255f)) }
        Chip("Brighten") { onChange(listOf(0f to 0f, 128f to 165f, 255f to 255f)) }
        Chip("Darken") { onChange(listOf(0f to 0f, 128f to 95f, 255f to 255f)) }
        Chip("Fade") { onChange(listOf(0f to 40f, 255f to 230f)) }
    }
}
