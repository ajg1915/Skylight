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
import androidx.compose.material.icons.outlined.Approval
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ChangeHistory
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Texture
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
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
import com.skylight.editor.ToolGroup

@Suppress("DEPRECATION")
fun toolIcon(t: Tool): ImageVector = when (t) {
    Tool.Move -> Icons.Outlined.OpenWith
    Tool.Marquee -> Icons.Outlined.CropFree
    Tool.Lasso -> Icons.Outlined.Gesture
    Tool.Wand -> Icons.Outlined.AutoFixHigh
    Tool.Crop -> Icons.Outlined.Crop
    Tool.Eyedropper -> Icons.Outlined.Colorize
    Tool.SpotHeal -> Icons.Outlined.Healing
    Tool.Heal -> Icons.Outlined.Healing
    Tool.Brush -> Icons.Outlined.Brush
    Tool.Pencil -> Icons.Outlined.Edit
    Tool.Clone -> Icons.Outlined.Approval
    Tool.Eraser -> EraserIcon
    Tool.MagicEraser -> Icons.Outlined.AutoAwesome
    Tool.Bucket -> Icons.Outlined.FormatColorFill
    Tool.Gradient -> Icons.Outlined.Gradient
    Tool.Blur -> Icons.Outlined.BlurOn
    Tool.Sharpen -> Icons.Outlined.ChangeHistory
    Tool.Smudge -> Icons.Outlined.TouchApp
    Tool.Dodge -> Icons.Outlined.WbSunny
    Tool.Burn -> Icons.Outlined.PanTool
    Tool.Sponge -> Icons.Outlined.Opacity
    Tool.Pen -> Icons.Outlined.Draw
    Tool.Text -> Icons.Outlined.TextFields
    Tool.Shape -> Icons.Outlined.Category
}

// ======================= Top application bar =======================

@Composable
fun TopBar(
    state: EditorState,
    sheet: Sheet,
    panel: SidePanel,
    onBack: () -> Unit,
    onPlace: () -> Unit,
    onSheet: (Sheet) -> Unit,
    onPanel: (SidePanel) -> Unit,
    onSave: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(SkyColors.Panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
        BarIcon(Icons.AutoMirrored.Outlined.Undo, "Undo", enabled = state.canUndo) { state.undo() }
        BarIcon(Icons.AutoMirrored.Outlined.Redo, "Redo", enabled = state.canRedo) { state.redo() }
        Spacer(Modifier.width(12.dp))
        BarIcon(Icons.Outlined.AddPhotoAlternate, "Place image", onClick = onPlace)
        BarIcon(Icons.Outlined.Tune, "Adjustments", selected = sheet == Sheet.Adjust) { onSheet(Sheet.Adjust) }
        BarIcon(Icons.Outlined.Filter, "Filters", selected = sheet == Sheet.Filters) { onSheet(Sheet.Filters) }
        BarIcon(Icons.Outlined.PhotoFilter, "Color looks", selected = sheet == Sheet.Looks) { onSheet(Sheet.Looks) }
        BarIcon(Icons.Outlined.Texture, "Overlays", selected = sheet == Sheet.Overlays) { onSheet(Sheet.Overlays) }
        BarIcon(Icons.Outlined.History, "History", selected = panel == SidePanel.History) { onPanel(SidePanel.History) }
        BarIcon(Icons.Outlined.CollectionsBookmark, "Library", selected = panel == SidePanel.Library) { onPanel(SidePanel.Library) }
        BarIcon(Icons.Outlined.Layers, "Layers", selected = panel == SidePanel.Layers) { onPanel(SidePanel.Layers) }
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
        ToolGroup.entries.forEach { g ->
            val inGroup = state.tool.group == g
            val shown = if (inGroup) state.tool else state.toolForGroup(g)
            val multi = Tool.entries.count { it.group == g } > 1
            RailItem(shown, multi, selected = inGroup) { state.selectTool(state.toolForGroup(g)) }
            if (g == ToolGroup.Wand || g == ToolGroup.Eyedropper || g == ToolGroup.Gradient || g == ToolGroup.Dodge) {
                HorizontalDivider(Modifier.width(28.dp).padding(vertical = 3.dp), color = SkyColors.Divider, thickness = 0.5.dp)
            }
        }
        Spacer(Modifier.height(10.dp))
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

/** Rail button: icon with its name underneath; a small corner tick marks grouped tools. */
@Composable
private fun RailItem(t: Tool, multi: Boolean, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = 3.dp, vertical = 1.dp)
            .width(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(toolIcon(t), t.label, tint = if (selected) SkyColors.Accent else SkyColors.Text, modifier = Modifier.size(22.dp))
            Text(t.short, color = if (selected) SkyColors.Accent else SkyColors.Muted, fontSize = 9.sp, maxLines = 1)
        }
        if (multi) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(4.dp)
                    .background(if (selected) SkyColors.Accent else SkyColors.Muted)
            )
        }
    }
}

// ======================= Tool options bar =======================

@Composable
fun OptionsBar(state: EditorState, busy: (suspend () -> Unit) -> Unit) {
    val t = state.tool
    Column(Modifier.fillMaxWidth().background(SkyColors.Bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Switch between tools that share a rail button.
            val siblings = Tool.entries.filter { it.group == t.group }
            if (siblings.size > 1) {
                siblings.forEach { s -> Chip(s.short, icon = toolIcon(s), selected = s == t) { state.selectTool(s) } }
                Spacer(Modifier.width(4.dp))
            } else {
                Icon(toolIcon(t), null, tint = SkyColors.Accent, modifier = Modifier.size(18.dp))
                Text(t.label, color = SkyColors.Text, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, end = 8.dp))
            }

            when (t) {
                Tool.Brush, Tool.Pencil, Tool.Eraser -> {
                    if (state.editingMask && state.activeLayer?.mask != null) {
                        Chip("Editing mask", selected = true) { state.editingMask = false }
                        Chip("Black (hide)") { state.fgColor = android.graphics.Color.BLACK }
                        Chip("White (show)") { state.fgColor = android.graphics.Color.WHITE }
                    }
                    SizeSlider(state)
                    if (t != Tool.Pencil) HardnessSlider(state)
                    MiniSlider("Opacity", "${(state.brushOpacity * 100).toInt()}%", state.brushOpacity, 0.02f..1f) { state.brushOpacity = it }
                }
                Tool.MagicEraser -> {
                    MiniSlider("Tolerance", "${state.bucketTolerance.toInt()}", state.bucketTolerance, 0f..255f) { state.bucketTolerance = it }
                    Hint("Tap a color to erase it (great for knocking out backgrounds).")
                }
                Tool.Clone, Tool.Heal -> {
                    Chip("Set source", icon = Icons.Outlined.MyLocation, selected = state.pickingSource || state.cloneSource == null) {
                        state.clearCloneSource()
                    }
                    Chip("Aligned", selected = state.cloneAligned) { state.cloneAligned = !state.cloneAligned }
                    SizeSlider(state)
                    HardnessSlider(state)
                    if (t == Tool.Clone) {
                        MiniSlider("Opacity", "${(state.brushOpacity * 100).toInt()}%", state.brushOpacity, 0.02f..1f) { state.brushOpacity = it }
                    }
                }
                Tool.SpotHeal -> {
                    SizeSlider(state)
                    Hint("Paint over a spot or blemish to remove it.")
                }
                Tool.Blur, Tool.Sharpen, Tool.Smudge -> {
                    SizeSlider(state)
                    HardnessSlider(state)
                    StrengthSlider(state, "Strength")
                }
                Tool.Dodge, Tool.Burn -> {
                    SizeSlider(state)
                    HardnessSlider(state)
                    StrengthSlider(state, "Exposure")
                }
                Tool.Sponge -> {
                    Chip("Saturate", selected = state.spongeSaturate) { state.spongeSaturate = true }
                    Chip("Desaturate", selected = !state.spongeSaturate) { state.spongeSaturate = false }
                    SizeSlider(state)
                    StrengthSlider(state, "Flow")
                }
                Tool.Crop -> {
                    Chip("Apply", icon = Icons.Outlined.Check, selected = true) { busy { state.applyCrop() } }
                    Chip("Reset", icon = Icons.Outlined.RestartAlt) { state.resetCrop() }
                    Chip("Free", selected = state.cropAspect == null) { state.setCropAspectRatio(null) }
                    Chip("Original") { state.setCropAspectRatio(0f) }
                    listOf("1:1" to 1f, "4:5" to 0.8f, "9:16" to 9f / 16f, "16:9" to 16f / 9f, "3:2" to 1.5f).forEach { (label, r) ->
                        Chip(label, selected = state.cropAspect?.let { kotlin.math.abs(it - r) < 0.001f } == true) { state.setCropAspectRatio(r) }
                    }
                    Chip("Rotate", icon = Icons.Outlined.RotateLeft) { busy { state.rotateCanvas(clockwise = false) } }
                    Chip("Rotate", icon = Icons.Outlined.RotateRight) { busy { state.rotateCanvas(clockwise = true) } }
                    Chip("Flip H", icon = Icons.Outlined.Flip) { busy { state.flipCanvas(horizontal = true) } }
                    Chip("Flip V", icon = Icons.Outlined.Flip) { busy { state.flipCanvas(horizontal = false) } }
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
                    Chip("Flip H", icon = Icons.Outlined.Flip) { busy { state.flipLayer(horizontal = true) } }
                    Chip("Flip V", icon = Icons.Outlined.Flip) { busy { state.flipLayer(horizontal = false) } }
                    Hint("Drag to move  •  corner dot resizes  •  top dot rotates")
                    if (state.hasSelection) SelectionChips(state, busy)
                }
                Tool.Pen -> {
                    Chip("Make selection", enabled = state.penPoints.size >= 3) { busy { state.penToSelection() } }
                    Chip("Save path", enabled = state.penPoints.size >= 2) { busy { state.penSave() } }
                    Chip("Stroke", enabled = state.penPoints.size >= 2) { busy { state.strokeWorkPath() } }
                    Chip("Fill", enabled = state.penPoints.size >= 3) { busy { state.fillWorkPath() } }
                    Chip("Undo point", enabled = state.penPoints.isNotEmpty()) { state.penUndoPoint() }
                    Chip("Clear", enabled = state.penPoints.isNotEmpty(), danger = true) { state.penClear() }
                    Hint(if (state.penClosed) "Shape closed." else "Tap to add points. Tap the first point to close.")
                }
                Tool.Text -> Hint("Tap the canvas to add text. Tap existing text to edit it.")
                Tool.Eyedropper -> Hint("Tap anywhere to pick the foreground color.")
            }
        }
        HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp)
    }
}

@Composable
private fun SizeSlider(state: EditorState) {
    MiniSlider("Size", "${state.brushSize.toInt()}px", state.brushSize, 1f..400f) { state.brushSize = it }
}

@Composable
private fun HardnessSlider(state: EditorState) {
    MiniSlider("Hardness", "${((1 - state.brushSoftness) * 100).toInt()}%", 1f - state.brushSoftness, 0f..1f) { state.brushSoftness = 1f - it }
}

@Composable
private fun StrengthSlider(state: EditorState, label: String) {
    MiniSlider(label, "${(state.toolStrength * 100).toInt()}%", state.toolStrength, 0.05f..1f) { state.toolStrength = it }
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
