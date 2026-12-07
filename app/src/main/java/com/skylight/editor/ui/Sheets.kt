package com.skylight.editor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.Adjust
import com.skylight.editor.EditorState
import com.skylight.editor.Look
import com.skylight.editor.OverlayKind

enum class Sheet { None, Adjust, AdjustProps, Style, Filters, Looks, Overlays, ColorFg, ColorBg }

@Composable
fun SheetContainer(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(SkyColors.Panel)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        content = content,
    )
}

@Composable
private fun CloseX(onClose: () -> Unit) {
    BarIcon(Icons.Outlined.Close, "Close", size = 32.dp, onClick = onClose)
}

// ======================= Adjustments =======================

@Composable
fun AdjustSheet(
    state: EditorState,
    busy: (suspend () -> Unit) -> Unit,
    onRemoveBackground: () -> Unit,
    onClose: () -> Unit,
) {
    var a by remember { mutableStateOf(Adjust()) }
    LaunchedEffect(a) { state.previewMatrix = if (a.isIdentity) null else a.matrix() }
    DisposableEffect(Unit) { onDispose { state.previewMatrix = null } }

    SheetContainer {
        SheetTitle("Adjustments") { CloseX(onClose) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Remove background", icon = Icons.Outlined.ContentCut, onClick = onRemoveBackground)
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState())) {
            Label("Light")
            RowSlider("Brightness", a.brightness.toInt().toString(), a.brightness, -100f..100f) { a = a.copy(brightness = it) }
            RowSlider("Contrast", a.contrast.toInt().toString(), a.contrast, -100f..100f) { a = a.copy(contrast = it) }
            RowSlider("Exposure", "%.1f".format(a.exposure), a.exposure, -2f..2f) { a = a.copy(exposure = it) }
            Label("Levels")
            RowSlider("Black point", a.black.toInt().toString(), a.black, 0f..120f) { a = a.copy(black = it) }
            RowSlider("White point", a.white.toInt().toString(), a.white, 135f..255f) { a = a.copy(white = it) }
            Label("Color")
            RowSlider("Saturation", a.saturation.toInt().toString(), a.saturation, -100f..100f) { a = a.copy(saturation = it) }
            RowSlider("Hue", a.hue.toInt().toString(), a.hue, -180f..180f) { a = a.copy(hue = it) }
            RowSlider("Warmth", a.warmth.toInt().toString(), a.warmth, -100f..100f) { a = a.copy(warmth = it) }
            RowSlider("Tint", a.tint.toInt().toString(), a.tint, -100f..100f) { a = a.copy(tint = it) }
            Label("Color balance")
            RowSlider("Red", a.red.toInt().toString(), a.red, -100f..100f) { a = a.copy(red = it) }
            RowSlider("Green", a.green.toInt().toString(), a.green, -100f..100f) { a = a.copy(green = it) }
            RowSlider("Blue", a.blue.toInt().toString(), a.blue, -100f..100f) { a = a.copy(blue = it) }
        }
        ApplyRow(
            canApply = !a.isIdentity,
            onReset = { a = Adjust() },
            onCancel = onClose,
            onApply = {
                val m = a.matrix()
                busy { state.applyMatrix(m, "Adjustments") }
                onClose()
            },
        )
        Text(
            if (state.hasSelection) "Applies inside the selection on the active layer." else "Applies to the active layer.",
            color = SkyColors.Muted, fontSize = 11.sp,
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = SkyColors.Accent, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

@Composable
private fun ApplyRow(canApply: Boolean, onReset: () -> Unit, onCancel: () -> Unit, onApply: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onReset) { Text("Reset", color = SkyColors.Muted) }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onCancel) { Text("Cancel", color = SkyColors.Text) }
        Button(
            onClick = onApply,
            enabled = canApply,
            colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Accent),
        ) { Text("Apply") }
    }
}

// ======================= Color looks =======================

@Composable
fun LooksSheet(state: EditorState, busy: (suspend () -> Unit) -> Unit, onClose: () -> Unit) {
    var chosen by remember { mutableStateOf(Look.Original) }
    val layerBmp = state.activeLayer?.bitmap
    val thumb = remember(layerBmp) {
        val flat = state.flatten(android.graphics.Color.WHITE)
        val s = 140f / maxOf(flat.width, flat.height)
        android.graphics.Bitmap.createScaledBitmap(flat, (flat.width * s).toInt().coerceAtLeast(1), (flat.height * s).toInt().coerceAtLeast(1), true)
            .also { flat.recycle() }
            .asImageBitmap()
    }
    LaunchedEffect(chosen) { state.previewMatrix = if (chosen == Look.Original) null else chosen.matrix() }
    DisposableEffect(Unit) { onDispose { state.previewMatrix = null } }

    SheetContainer {
        SheetTitle("Color looks") { CloseX(onClose) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Look.entries) { look ->
                val sel = look == chosen
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { chosen = look }) {
                    Image(
                        bitmap = thumb,
                        contentDescription = look.label,
                        contentScale = ContentScale.Crop,
                        colorFilter = if (look == Look.Original) null else ColorFilter.colorMatrix(ColorMatrix(look.matrix().array)),
                        modifier = Modifier
                            .size(74.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(if (sel) 2.dp else 0.dp, if (sel) SkyColors.Accent else Color.Transparent, RoundedCornerShape(8.dp)),
                    )
                    Text(look.label, color = if (sel) SkyColors.Accent else SkyColors.Text, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        ApplyRow(
            canApply = chosen != Look.Original,
            onReset = { chosen = Look.Original },
            onCancel = onClose,
            onApply = {
                val m = chosen.matrix()
                val label = "Look: ${chosen.label}"
                busy { state.applyMatrix(m, label) }
                onClose()
            },
        )
        Text("Previews show the whole image; the look applies to the active layer.", color = SkyColors.Muted, fontSize = 11.sp)
    }
}

// ======================= Overlays =======================

@Composable
fun OverlaysSheet(state: EditorState, busy: (suspend () -> Unit) -> Unit, onClose: () -> Unit) {
    val previews = remember { OverlayKind.entries.associateWith { it.render(160, 160, seed = 7).asImageBitmap() } }
    SheetContainer {
        SheetTitle("Overlays") { CloseX(onClose) }
        Text(
            "Each overlay lands on its own layer with a blend mode set. Change it any time in Layers.",
            color = SkyColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 8.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(max = 260.dp),
        ) {
            items(OverlayKind.entries) { kind ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { busy { state.addOverlay(kind) } },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF4A5A6A)),
                    ) {
                        Image(
                            bitmap = previews.getValue(kind),
                            contentDescription = kind.label,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(64.dp),
                        )
                    }
                    Text(
                        kind.label, color = SkyColors.Text, fontSize = 10.sp, maxLines = 1,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(kind.blend.label, color = SkyColors.Muted, fontSize = 9.sp, maxLines = 1)
                }
            }
        }
    }
}

// ======================= Color =======================

@Composable
fun ColorSheet(state: EditorState, foreground: Boolean, onClose: () -> Unit) {
    SheetContainer {
        SheetTitle(if (foreground) "Foreground color" else "Background color") { CloseX(onClose) }
        ColorPanel(if (foreground) state.fgColor else state.bgColor) {
            if (foreground) state.fgColor = it else state.bgColor = it
        }
        Spacer(Modifier.width(1.dp))
    }
}
