package com.skylight.editor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.EditorState
import com.skylight.editor.Tool
import android.graphics.Color as AColor

private val panelShape = RoundedCornerShape(20.dp)

// ======================= Top bar =======================

@Composable
fun TopBar(
    state: EditorState,
    panel: Panel,
    modifier: Modifier,
    onBack: () -> Unit,
    onFit: () -> Unit,
    onLayers: () -> Unit,
    onExport: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(panelShape)
            .background(SkyColors.Panel.copy(alpha = 0.94f))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
        Spacer(Modifier.weight(1f))
        BarIcon(Icons.AutoMirrored.Outlined.Undo, "Undo", enabled = state.canUndo) { state.undo() }
        BarIcon(Icons.AutoMirrored.Outlined.Redo, "Redo", enabled = state.canRedo) { state.redo() }
        BarIcon(Icons.Outlined.FitScreen, "Fit to screen", onClick = onFit)
        BarIcon(Icons.Outlined.Layers, "Layers", selected = panel == Panel.Layers, onClick = onLayers)
        BarIcon(Icons.Outlined.SaveAlt, "Save", tint = SkyColors.Sun, onClick = onExport)
    }
}

@Composable
private fun BarIcon(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    selected: Boolean = false,
    tint: Color = SkyColors.Text,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .padding(2.dp)
            .clip(CircleShape)
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.18f) else Color.Transparent),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = when {
                !enabled -> SkyColors.Muted.copy(alpha = 0.4f)
                selected -> SkyColors.Accent
                else -> tint
            },
        )
    }
}

// ======================= Bottom tool bar =======================

@Composable
fun ToolBar(state: EditorState, colorOpen: Boolean, onColor: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .clip(panelShape)
            .background(SkyColors.Panel.copy(alpha = 0.94f))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        LabeledSlider(
            label = "Size",
            valueText = "${state.brushSize.toInt()} px",
            value = state.brushSize,
            range = 1f..300f,
            onChange = { state.brushSize = it },
        )
        LabeledSlider(
            label = "Soft",
            valueText = "${(state.brushSoftness * 100).toInt()}%",
            value = state.brushSoftness,
            range = 0f..1f,
            onChange = { state.brushSoftness = it },
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolButton(Icons.Outlined.Brush, "Brush", state.tool == Tool.Brush) { state.tool = Tool.Brush }
            ToolButton(Icons.Outlined.AutoFixNormal, "Eraser", state.tool == Tool.Eraser) { state.tool = Tool.Eraser }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(state.brushColor))
                        .border(
                            width = if (colorOpen) 3.dp else 2.dp,
                            color = if (colorOpen) SkyColors.Accent else Color.White.copy(alpha = 0.7f),
                            shape = CircleShape,
                        )
                        .clickable(onClick = onColor)
                )
                Text("Color", fontSize = 11.sp, color = SkyColors.Muted)
            }
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.18f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (selected) SkyColors.Accent else SkyColors.Text)
        Text(label, fontSize = 11.sp, color = if (selected) SkyColors.Accent else SkyColors.Muted)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinished: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.width(40.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.weight(1f).height(32.dp),
            colors = SliderDefaults.colors(
                thumbColor = SkyColors.Accent,
                activeTrackColor = SkyColors.Accent,
                inactiveTrackColor = SkyColors.PanelHigh,
            ),
        )
        Text(valueText, color = SkyColors.Text, fontSize = 12.sp, modifier = Modifier.width(52.dp).padding(start = 8.dp))
    }
}

// ======================= Color panel =======================

private val swatches = listOf(
    0xFF000000, 0xFFFFFFFF, 0xFF8A93A3, 0xFFE63946, 0xFFFF7F11, 0xFFFFB703,
    0xFFFFE66D, 0xFF06D6A0, 0xFF2A9D8F, 0xFF8ECAE6, 0xFF219EBC, 0xFF002D72,
    0xFF7B2CBF, 0xFFFF70A6, 0xFF8B5E3C, 0xFFFF5910,
).map { it.toInt() }

@Composable
fun ColorPanel(state: EditorState) {
    val hsv = remember(state.brushColor) {
        FloatArray(3).also { AColor.colorToHSV(state.brushColor, it) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(panelShape)
            .background(SkyColors.Panel.copy(alpha = 0.96f))
            .padding(14.dp)
    ) {
        // Swatches: two rows of eight
        swatches.chunked(8).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { c ->
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(
                                if (c == state.brushColor) 3.dp else 1.dp,
                                if (c == state.brushColor) SkyColors.Accent else Color.White.copy(alpha = 0.25f),
                                CircleShape,
                            )
                            .clickable { state.brushColor = c }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        GradientSlider(
            label = "Hue",
            value = hsv[0] / 360f,
            brush = Brush.horizontalGradient(
                (0..6).map { Color(AColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
            ),
        ) { state.brushColor = AColor.HSVToColor(floatArrayOf(it * 360f, hsv[1].coerceAtLeast(0.05f), hsv[2].coerceAtLeast(0.05f))) }

        GradientSlider(
            label = "Sat",
            value = hsv[1],
            brush = Brush.horizontalGradient(
                listOf(
                    Color(AColor.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2]))),
                    Color(AColor.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2]))),
                )
            ),
        ) { state.brushColor = AColor.HSVToColor(floatArrayOf(hsv[0], it, hsv[2])) }

        GradientSlider(
            label = "Light",
            value = hsv[2],
            brush = Brush.horizontalGradient(
                listOf(Color.Black, Color(AColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f))))
            ),
        ) { state.brushColor = AColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], it)) }
    }
}

@Composable
private fun GradientSlider(label: String, value: Float, brush: Brush, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.width(44.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(brush)
            )
            Slider(
                value = value.coerceIn(0f, 1f),
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth().height(32.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
            )
        }
    }
}

// ======================= Layers panel =======================

@Composable
fun LayersPanel(state: EditorState, modifier: Modifier, onDismiss: () -> Unit) {
    val active = state.activeLayer
    Column(
        modifier
            .width(268.dp)
            .fillMaxHeight(0.72f)
            .padding(end = 10.dp)
            .clip(panelShape)
            .background(SkyColors.Panel.copy(alpha = 0.97f))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Layers", color = SkyColors.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Close, "Close", tint = SkyColors.Muted)
            }
        }
        Spacer(Modifier.height(6.dp))

        // Top layer first, like Photoshop.
        LazyColumn(
            Modifier.weight(1f, fill = true).heightIn(min = 60.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(state.layers.asReversed(), key = { it.id }) { layer ->
                val selected = layer.id == state.activeLayerId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) SkyColors.Accent.copy(alpha = 0.16f) else SkyColors.PanelHigh)
                        .clickable { state.activeLayerId = layer.id }
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFDDE1E6)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = layer.bitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            alpha = if (layer.visible) 1f else 0.35f,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            layer.name,
                            color = if (selected) SkyColors.Accent else SkyColors.Text,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("${(layer.opacity * 100).toInt()}%", color = SkyColors.Muted, fontSize = 11.sp)
                    }
                    IconButton(onClick = { state.toggleVisible(layer.id) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (layer.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            "Show or hide",
                            tint = if (layer.visible) SkyColors.Text else SkyColors.Muted,
                        )
                    }
                }
            }
        }

        if (active != null) {
            Spacer(Modifier.height(8.dp))
            var dragStart by remember(active.id) { mutableStateOf<Float?>(null) }
            LabeledSlider(
                label = "Opac",
                valueText = "${(active.opacity * 100).toInt()}%",
                value = active.opacity,
                range = 0f..1f,
                onChange = {
                    if (dragStart == null) dragStart = active.opacity
                    state.setOpacityLive(active.id, it)
                },
                onFinished = {
                    dragStart?.let { state.commitOpacity(active.id, it) }
                    dragStart = null
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SmallAction(Icons.Outlined.Add, "Add") { state.addLayer() }
                SmallAction(Icons.Outlined.ContentCopy, "Copy") { state.duplicateLayer(active.id) }
                SmallAction(Icons.Outlined.ArrowUpward, "Up") { state.moveLayer(active.id, up = true) }
                SmallAction(Icons.Outlined.ArrowDownward, "Down") { state.moveLayer(active.id, up = false) }
                SmallAction(
                    Icons.Outlined.Delete, "Delete",
                    enabled = state.layers.size > 1,
                    tint = Color(0xFFFF6B6B),
                ) { state.deleteLayer(active.id) }
            }
        }
    }
}

@Composable
private fun SmallAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = SkyColors.Text,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (enabled) tint else SkyColors.Muted.copy(alpha = 0.4f), modifier = Modifier.size(22.dp))
        Text(label, fontSize = 10.sp, color = SkyColors.Muted)
    }
}
