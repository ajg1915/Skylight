package com.skylight.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Texture
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.EditorState
import com.skylight.editor.ImageOps
import com.skylight.editor.Tool

fun toolIcon(t: Tool): ImageVector = when (t) {
    Tool.Move -> Icons.Outlined.OpenWith
    Tool.Marquee -> Icons.Outlined.CropFree
    Tool.Lasso -> Icons.Outlined.Gesture
    Tool.Wand -> Icons.Outlined.AutoFixHigh
    Tool.Brush -> Icons.Outlined.Brush
    Tool.Eraser -> EraserIcon
    Tool.Bucket -> Icons.Outlined.FormatColorFill
    Tool.Gradient -> Icons.Outlined.Gradient
    Tool.Text -> Icons.Outlined.TextFields
    Tool.Shape -> Icons.Outlined.Category
    Tool.Eyedropper -> Icons.Outlined.Colorize
}

// ======================= Top application bar =======================

@Composable
fun TopBar(
    state: EditorState,
    sheet: Sheet,
    layersOpen: Boolean,
    onBack: () -> Unit,
    onPlace: () -> Unit,
    onSheet: (Sheet) -> Unit,
    onLayers: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(SkyColors.Panel)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
        BarIcon(Icons.AutoMirrored.Outlined.Undo, "Undo", enabled = state.canUndo) { state.undo() }
        BarIcon(Icons.AutoMirrored.Outlined.Redo, "Redo", enabled = state.canRedo) { state.redo() }
        Spacer(Modifier.weight(1f))
        BarIcon(Icons.Outlined.AddPhotoAlternate, "Place image", onClick = onPlace)
        BarIcon(Icons.Outlined.Tune, "Adjustments", selected = sheet == Sheet.Adjust) { onSheet(Sheet.Adjust) }
        BarIcon(Icons.Outlined.Filter, "Color looks", selected = sheet == Sheet.Looks) { onSheet(Sheet.Looks) }
        BarIcon(Icons.Outlined.Texture, "Overlays", selected = sheet == Sheet.Overlays) { onSheet(Sheet.Overlays) }
        BarIcon(Icons.Outlined.Layers, "Layers", selected = layersOpen, onClick = onLayers)
        BarIcon(Icons.Outlined.SaveAlt, "Save", tint = SkyColors.Accent, onClick = onSave)
    }
    HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp)
}

// ======================= Left tool rail =======================

@Composable
fun ToolRail(state: EditorState, onPickColor: (fg: Boolean) -> Unit) {
    Column(
        Modifier
            .width(58.dp)
            .fillMaxHeight()
            .background(SkyColors.Panel)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Tool.entries.forEach { t ->
            RailItem(t, selected = state.tool == t) { selectTool(state, t) }
            if (t == Tool.Wand || t == Tool.Gradient) {
                HorizontalDivider(Modifier.width(28.dp).padding(vertical = 3.dp), color = SkyColors.Divider, thickness = 0.5.dp)
            }
        }
        Spacer(Modifier.height(10.dp))
        // Foreground / background color chips, like Photoshop.
        Box(Modifier.size(42.dp)) {
            Box(
                Modifier
                    .offset(14.dp, 14.dp)
                    .size(24.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.7f))
                    .background(Color(state.bgColor))
                    .clickable { onPickColor(false) }
            )
            Box(
                Modifier
                    .size(26.dp)
                    .border(1.dp, Color.White)
                    .background(Color(state.fgColor))
                    .clickable { onPickColor(true) }
            )
        }
        BarIcon(Icons.Outlined.SwapVert, "Swap colors", size = 32.dp) {
            val f = state.fgColor; state.fgColor = state.bgColor; state.bgColor = f
        }
    }
}

// ======================= Tool options bar =======================

@Composable
fun OptionsBar(state: EditorState, busy: (suspend () -> Unit) -> Unit) {
    Column(Modifier.fillMaxWidth().background(SkyColors.Bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(toolIcon(state.tool), null, tint = SkyColors.Accent, modifier = Modifier.size(18.dp))
            Text(state.tool.label, color = SkyColors.Text, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, end = 8.dp))
            when (state.tool) {
                Tool.Brush, Tool.Eraser -> {
                    Chip("Brush", icon = Icons.Outlined.Brush, selected = state.tool == Tool.Brush) { selectTool(state, Tool.Brush) }
                    Chip("Eraser", icon = EraserIcon, selected = state.tool == Tool.Eraser) { selectTool(state, Tool.Eraser) }
                    MiniSlider("Size", "${state.brushSize.toInt()}px", state.brushSize, 1f..400f) { state.brushSize = it }
                    MiniSlider("Hardness", "${((1 - state.brushSoftness) * 100).toInt()}%", 1f - state.brushSoftness, 0f..1f) { state.brushSoftness = 1f - it }
                    MiniSlider("Opacity", "${(state.brushOpacity * 100).toInt()}%", state.brushOpacity, 0.02f..1f) { state.brushOpacity = it }
                }
                Tool.Bucket -> {
                    MiniSlider("Tolerance", "${state.bucketTolerance.toInt()}", state.bucketTolerance, 0f..255f) { state.bucketTolerance = it }
                    Chip("Fill selection", enabled = state.hasSelection) { busy { state.fillSelection() } }
                }
                Tool.Wand -> {
                    MiniSlider("Tolerance", "${state.wandTolerance.toInt()}", state.wandTolerance, 0f..255f) { state.wandTolerance = it }
                    SelectionChips(state, busy)
                }
                Tool.Marquee, Tool.Lasso -> SelectionChips(state, busy)
                Tool.Gradient -> {
                    ImageOps.GradientType.entries.forEach { g ->
                        Chip(g.label, selected = state.gradientType == g) { state.gradientType = g }
                    }
                    Chip("FG → BG", selected = !state.gradientToTransparent) { state.gradientToTransparent = false }
                    Chip("FG → Clear", selected = state.gradientToTransparent) { state.gradientToTransparent = true }
                }
                Tool.Shape -> {
                    ImageOps.ShapeType.entries.forEach { s ->
                        Chip(s.label, selected = state.shapeType == s) { state.shapeType = s }
                    }
                    Chip("Fill", selected = state.shapeFill) { state.shapeFill = true }
                    Chip("Outline", selected = !state.shapeFill) { state.shapeFill = false }
                    MiniSlider("Stroke", "${state.shapeStroke.toInt()}px", state.shapeStroke, 1f..80f) { state.shapeStroke = it }
                }
                Tool.Move -> {
                    Hint("Drag to move  •  corner dot resizes  •  top dot rotates")
                    if (state.hasSelection) SelectionChips(state, busy)
                }
                Tool.Text -> Hint("Tap the canvas to add text. With a text layer selected, tap it to edit.")
                Tool.Eyedropper -> Hint("Tap anywhere to pick the foreground color.")
            }
        }
        HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp)
    }
}

@Composable
private fun SelectionChips(state: EditorState, busy: (suspend () -> Unit) -> Unit) {
    Chip("All", icon = Icons.Outlined.SelectAll) { state.selectAll() }
    Chip("Deselect", enabled = state.hasSelection) { state.deselect() }
    Chip("Invert", enabled = state.hasSelection) { busy { state.invertSelection() } }
    Chip("Copy to layer", icon = Icons.Outlined.ContentCopy, enabled = state.hasSelection) { busy { state.selectionToNewLayer(cut = false) } }
    Chip("Cut to layer", icon = Icons.Outlined.ContentCut, enabled = state.hasSelection) { busy { state.selectionToNewLayer(cut = true) } }
    Chip("Fill", icon = Icons.Outlined.FormatColorFill, enabled = state.hasSelection) { busy { state.fillSelection() } }
    Chip("Delete", icon = Icons.Outlined.Delete, enabled = state.hasSelection, danger = true) { busy { state.deleteInSelection() } }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
}

fun selectTool(state: EditorState, t: Tool) {
    if (state.tool != t) {
        state.cancelStroke(); state.cancelMove(); state.cancelDrag(); state.cancelSelectDrag()
    }
    state.tool = t
}

/** Rail button: icon with its name underneath, Photoshop-style highlight when active. */
@Composable
private fun RailItem(t: Tool, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 3.dp, vertical = 1.dp)
            .width(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            toolIcon(t), t.label,
            tint = if (selected) SkyColors.Accent else SkyColors.Text,
            modifier = Modifier.size(22.dp),
        )
        Text(
            t.short,
            color = if (selected) SkyColors.Accent else SkyColors.Muted,
            fontSize = 9.sp,
            maxLines = 1,
        )
    }
}
