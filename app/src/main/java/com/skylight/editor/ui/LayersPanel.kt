package com.skylight.editor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.Blend
import com.skylight.editor.EditorState
import com.skylight.editor.Layer

@Composable
fun LayersPanel(
    state: EditorState,
    modifier: Modifier,
    busy: (suspend () -> Unit) -> Unit,
    onRemoveBackground: () -> Unit,
    onEditText: (Layer) -> Unit,
    onClose: () -> Unit,
) {
    val active = state.activeLayer
    var renaming by remember { mutableStateOf<Layer?>(null) }

    Column(
        modifier
            .width(286.dp)
            .fillMaxHeight()
            .background(SkyColors.Panel)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Layers", color = SkyColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            BarIcon(Icons.Outlined.Close, "Close", size = 32.dp, onClick = onClose)
        }

        if (active != null) {
            // Blend mode + opacity for the active layer, like the top of Photoshop's panel.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                BlendPicker(active.blend) { state.setBlend(active.id, it) }
                Spacer(Modifier.width(6.dp))
                BarIcon(
                    if (active.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    "Lock", selected = active.locked, size = 34.dp,
                ) { state.toggleLocked(active.id) }
            }
            var dragStart by remember(active.id) { mutableStateOf<Float?>(null) }
            RowSlider(
                "Opacity", "${(active.opacity * 100).toInt()}%", active.opacity, 0f..1f,
                onFinished = {
                    dragStart?.let { state.commitOpacity(active.id, it) }
                    dragStart = null
                },
            ) {
                if (dragStart == null) dragStart = active.opacity
                state.setOpacityLive(active.id, it)
            }
        }
        HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(state.layers.asReversed(), key = { it.id }) { layer ->
                LayerRow(
                    layer = layer,
                    selected = layer.id == state.activeLayerId,
                    onSelect = { state.activeLayerId = layer.id },
                    onToggle = { state.toggleVisible(layer.id) },
                )
            }
        }

        HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))
        if (active != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(Icons.Outlined.Add, "New") { state.addLayer() }
                Action(Icons.Outlined.ContentCopy, "Copy") { busy { state.duplicateLayer(active.id) } }
                Action(Icons.Outlined.ArrowUpward, "Up") { state.moveLayer(active.id, up = true) }
                Action(Icons.Outlined.ArrowDownward, "Down") { state.moveLayer(active.id, up = false) }
                Action(Icons.Outlined.Delete, "Delete", enabled = state.layers.size > 1, tint = SkyColors.Danger) {
                    state.deleteLayer(active.id)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(Icons.Outlined.CallMerge, "Merge", enabled = state.layers.indexOf(active) > 0) { busy { state.mergeDown(active.id) } }
                Action(Icons.Outlined.ViewDay, "Flatten", enabled = state.layers.size > 1) { busy { state.flattenAll() } }
                Action(Icons.Outlined.HighlightAlt, "Select") { busy { state.selectLayerPixels(active.id) } }
                Action(Icons.Outlined.ContentCut, "Cutout", onClick = onRemoveBackground)
                if (active.text != null) {
                    Action(Icons.Outlined.TextFields, "Edit") { onEditText(active) }
                } else {
                    Action(Icons.Outlined.Edit, "Rename") { renaming = active }
                }
            }
        }
    }

    renaming?.let { layer ->
        var name by remember(layer.id) { mutableStateOf(layer.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename layer") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { state.rename(layer.id, name); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LayerRow(layer: Layer, selected: Boolean, onSelect: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.25f) else SkyColors.PanelHigh)
            .clickable(onClick = onSelect)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(
            if (layer.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
            "Show or hide", size = 30.dp,
            tint = if (layer.visible) SkyColors.Text else SkyColors.Muted,
            onClick = onToggle,
        )
        Box(
            Modifier
                .size(width = 46.dp, height = 40.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFFCFCFCF)),
            contentAlignment = Alignment.Center,
        ) {
            if (layer.text != null) {
                Box(Modifier.fillMaxWidth().height(40.dp).background(Color(0xFF555555)), contentAlignment = Alignment.Center) {
                    Text("T", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
            } else {
                Image(
                    bitmap = layer.bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alpha = if (layer.visible) 1f else 0.4f,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                layer.name, color = if (selected) Color.White else SkyColors.Text, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                if (layer.blend != Blend.Normal) append(layer.blend.label).append("  ")
                if (layer.opacity < 0.995f) append("${(layer.opacity * 100).toInt()}%")
            }
            if (sub.isNotBlank()) Text(sub, color = SkyColors.Muted, fontSize = 10.sp, maxLines = 1)
        }
        if (layer.locked) Icon(Icons.Outlined.Lock, null, tint = SkyColors.Muted, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun BlendPicker(current: Blend, onPick: (Blend) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .width(200.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(SkyColors.PanelHigh)
                .clickable { open = true }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(current.label, color = SkyColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.ArrowDropDown, null, tint = SkyColors.Muted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Blend.entries.forEach { b ->
                DropdownMenuItem(
                    text = { Text(b.label, color = if (b == current) SkyColors.Accent else SkyColors.Text) },
                    onClick = { onPick(b); open = false },
                )
            }
        }
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = SkyColors.Text,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (enabled) tint else SkyColors.Muted.copy(alpha = 0.35f), modifier = Modifier.size(20.dp))
        Text(label, fontSize = 9.sp, color = SkyColors.Muted)
    }
}
