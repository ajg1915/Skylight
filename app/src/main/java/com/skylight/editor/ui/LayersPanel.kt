package com.skylight.editor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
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
    onStyle: (Long) -> Unit,
    onAdjustProps: (Long) -> Unit,
    onAddAdjustment: () -> Unit,
    onClose: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    Column(
        modifier
            .width(300.dp)
            .fillMaxHeight()
            .background(SkyColors.Panel)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Chip("Layers", selected = tab == 0) { tab = 0 }
            Chip("Channels", selected = tab == 1) { tab = 1 }
            Chip("Paths", selected = tab == 2) { tab = 2 }
            Spacer(Modifier.weight(1f))
            BarIcon(Icons.Outlined.Close, "Close", size = 32.dp, onClick = onClose)
        }
        Spacer(Modifier.height(6.dp))
        when (tab) {
            0 -> LayersTab(state, busy, onRemoveBackground, onEditText, onStyle, onAdjustProps, onAddAdjustment)
            1 -> ChannelsTab(state, busy)
            else -> PathsTab(state, busy)
        }
    }
}

// ======================= Layers =======================

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.LayersTab(
    state: EditorState,
    busy: (suspend () -> Unit) -> Unit,
    onRemoveBackground: () -> Unit,
    onEditText: (Layer) -> Unit,
    onStyle: (Long) -> Unit,
    onAdjustProps: (Long) -> Unit,
    onAddAdjustment: () -> Unit,
) {
    val active = state.activeLayer
    var renaming by remember { mutableStateOf<Layer?>(null) }
    var kindFilter by remember { mutableStateOf("All") }

    // Kind filter
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        listOf("All", "Pixel", "Text", "Adjustment", "Group").forEach { k ->
            Chip(k, selected = kindFilter == k) { kindFilter = k }
        }
    }
    Spacer(Modifier.height(4.dp))

    if (active != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlendPicker(active.blend) { state.setBlend(active.id, it) }
        }
        RowSlider(
            "Opacity", "${(active.opacity * 100).toInt()}%", active.opacity, 0f..1f,
            onFinished = { state.liveCommit("Layer Opacity") },
        ) { state.setOpacityLive(active.id, it) }
        if (!active.isGroup && active.adjust == null) {
            RowSlider(
                "Fill", "${(active.fill * 100).toInt()}%", active.fill, 0f..1f,
                onFinished = { state.liveCommit("Layer Fill") },
            ) { state.setFillLive(active.id, it) }
        }
        // Locks: transparent pixels, image pixels, position, all
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lock:", color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(end = 4.dp))
            BarIcon(Icons.Outlined.GridOn, "Lock transparent pixels", selected = active.lockTransparent, size = 34.dp) { state.toggleLockTransparent(active.id) }
            BarIcon(Icons.Outlined.Brush, "Lock image pixels", selected = active.lockPixels, size = 34.dp) { state.toggleLockPixels(active.id) }
            BarIcon(Icons.Outlined.OpenWith, "Lock position", selected = active.lockPosition, size = 34.dp) { state.toggleLockPosition(active.id) }
            BarIcon(Icons.Outlined.Lock, "Lock all", selected = active.locked, size = 34.dp) { state.toggleLocked(active.id) }
        }
        // Mask controls
        if (active.mask != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp)) {
                Chip(if (state.editingMask) "Editing mask" else "Editing pixels", selected = state.editingMask) {
                    state.editingMask = !state.editingMask
                }
                Chip("Invert") { busy { state.invertMask() } }
                Chip(if (active.maskEnabled) "Disable" else "Enable") { state.toggleMaskEnabled() }
                Chip("Apply") { busy { state.applyMask() } }
                Chip("Delete", danger = true) { state.deleteMask() }
            }
        }
    }
    HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

    // Rows: top layer first, children indented under their group.
    val rows = buildList {
        for (top in state.topLevel().asReversed()) {
            add(top)
            if (top.isGroup && !top.collapsed) addAll(state.childrenOf(top.id).asReversed())
        }
    }.filter { kindFilter == "All" || it.kind == kindFilter || (kindFilter == "Group" && it.parent != null) }

    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items(rows, key = { it.id }) { layer ->
            LayerRow(
                state = state,
                layer = layer,
                selected = layer.id == state.activeLayerId,
                onSelect = {
                    state.activeLayerId = layer.id
                    state.editingMask = false
                    if (layer.adjust != null) onAdjustProps(layer.id)
                },
                onSelectMask = { state.activeLayerId = layer.id; state.editingMask = true },
                onToggle = { state.toggleVisible(layer.id) },
                onCollapse = { state.toggleCollapse(layer.id) },
            )
        }
    }

    HorizontalDivider(color = SkyColors.Divider, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))
    if (active != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Action(Icons.Outlined.Add, "New") { state.addLayer() }
            if (active.isGroup) Action(Icons.Outlined.FolderOff, "Ungroup") { state.ungroup(active.id) }
            else Action(Icons.Outlined.CreateNewFolder, "Group") { state.groupActive() }
            Action(Icons.Outlined.ContentCopy, "Copy") { busy { state.duplicateLayer(active.id) } }
            Action(Icons.Outlined.ArrowUpward, "Up") { state.moveLayer(active.id, up = true) }
            Action(Icons.Outlined.ArrowDownward, "Down") { state.moveLayer(active.id, up = false) }
            Action(Icons.Outlined.Delete, "Delete", tint = SkyColors.Danger) { state.deleteLayer(active.id) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Action(Icons.Outlined.RadioButtonChecked, "Mask") { busy { state.addMask() } }
            Action(Icons.Outlined.AutoAwesome, "fx", enabled = !active.isGroup && active.adjust == null) { onStyle(active.id) }
            Action(Icons.Outlined.Tune, "Adjust", onClick = onAddAdjustment)
            Action(Icons.Outlined.CallMerge, "Merge") { busy { state.mergeDown(active.id) } }
            Action(Icons.Outlined.ViewDay, "Flatten", enabled = state.layers.size > 1) { busy { state.flattenAll() } }
            when {
                active.text != null -> Action(Icons.Outlined.Edit, "Text") { onEditText(active) }
                active.adjust != null -> Action(Icons.Outlined.Tune, "Props") { onAdjustProps(active.id) }
                else -> Action(Icons.Outlined.Edit, "Rename") { renaming = active }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Action(Icons.Outlined.HighlightAlt, "Select px") { busy { state.selectLayerPixels(active.id) } }
            Action(Icons.Outlined.ContentCut, "Cutout", onClick = onRemoveBackground)
            if (active.style?.any == true) Action(Icons.Outlined.Close, "Clear fx") { state.clearStyle(active.id) }
            if (active.text != null || active.adjust != null) Action(Icons.Outlined.Edit, "Rename") { renaming = active }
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
private fun LayerRow(
    state: EditorState,
    layer: Layer,
    selected: Boolean,
    onSelect: () -> Unit,
    onSelectMask: () -> Unit,
    onToggle: () -> Unit,
    onCollapse: () -> Unit,
) {
    val editingMask = selected && state.editingMask && layer.mask != null
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (layer.parent != null) 16.dp else 0.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.25f) else SkyColors.PanelHigh)
            .clickable(onClick = onSelect)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(
            if (layer.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
            "Show or hide", size = 30.dp,
            tint = if (layer.visible) SkyColors.Text else SkyColors.Muted,
            onClick = onToggle,
        )
        if (layer.isGroup) {
            BarIcon(if (layer.collapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, "Open or close group", size = 26.dp, onClick = onCollapse)
        }
        // Content thumbnail (tap = edit pixels)
        Box(
            Modifier
                .size(width = 42.dp, height = 36.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (layer.adjust != null || layer.isGroup || layer.text != null) Color(0xFF555555) else Color(0xFFCFCFCF))
                .border(if (selected && !editingMask) 2.dp else 0.dp, if (selected && !editingMask) Color.White else Color.Transparent, RoundedCornerShape(3.dp))
                .clickable(onClick = onSelect),
            contentAlignment = Alignment.Center,
        ) {
            when {
                layer.isGroup -> Icon(Icons.Outlined.Folder, null, tint = Color.White, modifier = Modifier.size(20.dp))
                layer.adjust != null -> Icon(adjIcon(layer.adjust.kind), null, tint = Color.White, modifier = Modifier.size(20.dp))
                layer.text != null -> Text("T", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                else -> Image(
                    bitmap = layer.bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alpha = if (layer.visible) 1f else 0.4f,
                )
            }
        }
        // Mask thumbnail (tap = edit mask)
        layer.mask?.let { m ->
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier
                    .size(width = 36.dp, height = 36.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Black)
                    .border(if (editingMask) 2.dp else 0.dp, if (editingMask) Color.White else Color.Transparent, RoundedCornerShape(3.dp))
                    .clickable(onClick = onSelectMask),
            ) {
                Image(
                    bitmap = m.asImageBitmap(),
                    contentDescription = "Layer mask",
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(Color.White),
                    alpha = if (layer.maskEnabled) 1f else 0.35f,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                layer.name, color = if (selected) Color.White else SkyColors.Text, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                if (layer.blend != Blend.Normal) append(layer.blend.label).append(' ')
                if (layer.opacity < 0.995f) append("${(layer.opacity * 100).toInt()}% ")
                if (layer.fill < 0.995f) append("fill ${(layer.fill * 100).toInt()}% ")
            }
            if (sub.isNotBlank()) Text(sub, color = SkyColors.Muted, fontSize = 9.sp, maxLines = 1)
        }
        if (layer.style?.any == true) Text("fx", color = SkyColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 3.dp))
        if (layer.locked || layer.lockPixels || layer.lockPosition || layer.lockTransparent) {
            Icon(Icons.Outlined.Lock, null, tint = SkyColors.Muted, modifier = Modifier.size(13.dp))
        }
    }
}

// ======================= Channels =======================

@Composable
private fun ChannelsTab(state: EditorState, busy: (suspend () -> Unit) -> Unit) {
    val thumb = remember(state.layers, state.width, state.height) {
        val flat = state.flatten(android.graphics.Color.WHITE)
        val s = 120f / maxOf(flat.width, flat.height)
        android.graphics.Bitmap.createScaledBitmap(flat, (flat.width * s).toInt().coerceAtLeast(1), (flat.height * s).toInt().coerceAtLeast(1), true)
            .also { flat.recycle() }.asImageBitmap()
    }
    Text("Tap a channel to view it. Use the circle to load it as a selection.", color = SkyColors.Muted, fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    listOf("RGB", "Red", "Green", "Blue").forEachIndexed { i, name ->
        val matrix = when (i) {
            1 -> floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
            2 -> floatArrayOf(0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
            3 -> floatArrayOf(0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
            else -> null
        }
        val sel = state.channelView == i
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (sel) SkyColors.Accent.copy(alpha = 0.25f) else SkyColors.PanelHigh)
                .clickable { state.channelView = i }
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                thumb, null,
                contentScale = ContentScale.Fit,
                colorFilter = matrix?.let { ColorFilter.colorMatrix(ColorMatrix(it)) },
                modifier = Modifier.size(width = 48.dp, height = 40.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(name, color = if (sel) Color.White else SkyColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            BarIcon(Icons.Outlined.HighlightAlt, "Load as selection", size = 32.dp) { busy { state.loadChannelSelection(i) } }
        }
    }
    if (state.channelView != 0) {
        Spacer(Modifier.height(6.dp))
        Chip("Back to full color") { state.channelView = 0 }
    }
}

// ======================= Paths =======================

@Composable
private fun PathsTab(state: EditorState, busy: (suspend () -> Unit) -> Unit) {
    Text("Draw paths with the Pen tool, or save any selection as a path.", color = SkyColors.Muted, fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        Chip("Save selection", icon = Icons.Outlined.Add, enabled = state.hasSelection) { busy { state.saveSelectionAsPath() } }
        if (state.penPoints.size >= 2) Chip("Save Pen path", icon = Icons.Outlined.Add) { busy { state.penSave() } }
    }
    Spacer(Modifier.height(6.dp))
    if (state.savedPaths.isEmpty()) Text("No saved paths yet.", color = SkyColors.Muted, fontSize = 12.sp)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(state.savedPaths) { i, p ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(SkyColors.PanelHigh)
                    .padding(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(width = 40.dp, height = 34.dp).clip(RoundedCornerShape(3.dp)).background(Color.Black)
                    ) {
                        Image(p.mask.asImageBitmap(), null, contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(p.name, color = SkyColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp)) {
                    Chip("Select") { state.loadPath(i) }
                    Chip("Stroke", enabled = p.path != null) { busy { state.strokeSavedPath(i) } }
                    Chip("Fill") { busy { state.fillSavedPath(i) } }
                    Chip("Delete", danger = true) { state.deletePath(i) }
                }
            }
        }
    }
}

// ======================= Shared bits =======================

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
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (enabled) tint else SkyColors.Muted.copy(alpha = 0.35f), modifier = Modifier.size(20.dp))
        Text(label, fontSize = 9.sp, color = SkyColors.Muted, maxLines = 1)
    }
}
