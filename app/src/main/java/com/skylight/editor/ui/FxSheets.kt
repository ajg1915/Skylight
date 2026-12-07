package com.skylight.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.EditorState
import com.skylight.editor.FilterKind
import com.skylight.editor.LayerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ======================= Filters =======================

@Composable
fun FiltersSheet(state: EditorState, busy: (suspend () -> Unit) -> Unit, onClose: () -> Unit) {
    var kind by remember { mutableStateOf<FilterKind?>(null) }
    var params by remember { mutableStateOf(mapOf<String, Float>()) }
    var working by remember { mutableStateOf(false) }

    // Re-render the preview shortly after the sliders stop moving.
    LaunchedEffect(kind, params) {
        val k = kind ?: return@LaunchedEffect
        delay(350)
        working = true
        try {
            withContext(Dispatchers.Default) { state.previewFilter(k, params) }
        } catch (e: OutOfMemoryError) {
            state.message = "Not enough memory to preview this filter"
        } finally {
            working = false
        }
    }
    DisposableEffect(Unit) { onDispose { state.cancelFilter() } }

    SheetContainer {
        SheetTitle("Filters") {
            if (working) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = SkyColors.Accent)
            BarIcon(Icons.Outlined.Close, "Close", size = 32.dp) { state.cancelFilter(); onClose() }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
            FilterKind.entries.forEach { f ->
                Chip(f.label, selected = kind == f) {
                    kind = f
                    params = f.defaults()
                }
            }
        }
        val k = kind
        if (k == null) {
            Text(
                "Pick a filter. It previews on the active layer${if (state.hasSelection) ", inside your selection" else ""}.",
                color = SkyColors.Muted, fontSize = 12.sp,
            )
        } else {
            Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                if (k.params.isEmpty()) Text("No settings for this filter.", color = SkyColors.Muted, fontSize = 12.sp)
                k.params.forEach { prm ->
                    val v = params[prm.key] ?: prm.default
                    RowSlider(prm.label, if (prm.decimals > 0) "%.${prm.decimals}f".format(v) else v.roundToInt().toString(), v, prm.min..prm.max) {
                        params = params + (prm.key to it)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { params = k.defaults() }) { Text("Reset", color = SkyColors.Muted) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { state.cancelFilter(); kind = null }) { Text("Cancel", color = SkyColors.Text) }
                Button(
                    onClick = {
                        val p = params
                        busy { state.applyFilter(k, p) }
                        kind = null
                    },
                    enabled = !working,
                    colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Accent),
                ) { Text("Apply") }
            }
        }
    }
}

// ======================= Layer Style (fx) =======================

@Composable
fun StyleSheet(state: EditorState, layerId: Long, onClose: () -> Unit) {
    val layer = state.layers.firstOrNull { it.id == layerId }
    if (layer == null || layer.adjust != null || layer.isGroup) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val st = layer.style ?: LayerStyle()
    var section by remember { mutableStateOf(0) }
    var colorFor by remember { mutableStateOf<String?>(null) }
    fun set(s: LayerStyle) = state.setStyleLive(layerId, s)

    SheetContainer {
        SheetTitle("Layer Style (fx)") {
            TextButton(onClick = { state.liveCommit("Layer Style"); onClose() }) { Text("Done", color = SkyColors.Accent) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
            listOf(
                "Drop Shadow" to st.shadowOn, "Stroke" to st.strokeOn, "Outer Glow" to st.glowOn,
                "Inner Shadow" to st.innerShadowOn, "Bevel" to st.bevelOn, "Color Overlay" to st.overlayOn,
            ).forEachIndexed { i, (name, on) ->
                Chip(if (on) "✓ $name" else name, selected = section == i) { section = i; colorFor = null }
            }
        }
        Column(Modifier.heightIn(max = 270.dp).verticalScroll(rememberScrollState())) {
            when (section) {
                0 -> {
                    Toggle("Drop Shadow", st.shadowOn) { set(st.copy(shadowOn = it)) }
                    ColorRow("Color", st.shadowColor) { colorFor = "shadow" }
                    RowSlider("Opacity", "${(st.shadowOpacity * 100).roundToInt()}%", st.shadowOpacity, 0f..1f) { set(st.copy(shadowOn = true, shadowOpacity = it)) }
                    RowSlider("Angle", "${st.shadowAngle.roundToInt()}°", st.shadowAngle, 0f..360f) { set(st.copy(shadowOn = true, shadowAngle = it)) }
                    RowSlider("Distance", "${st.shadowDistance.roundToInt()}", st.shadowDistance, 0f..120f) { set(st.copy(shadowOn = true, shadowDistance = it)) }
                    RowSlider("Size", "${st.shadowSize.roundToInt()}", st.shadowSize, 0f..80f) { set(st.copy(shadowOn = true, shadowSize = it)) }
                }
                1 -> {
                    Toggle("Stroke", st.strokeOn) { set(st.copy(strokeOn = it)) }
                    ColorRow("Color", st.strokeColor) { colorFor = "stroke" }
                    RowSlider("Size", "${st.strokeSize.roundToInt()}", st.strokeSize, 1f..60f) { set(st.copy(strokeOn = true, strokeSize = it)) }
                    Text("Great for DTF: a solid outline keeps thin designs printing clean.", color = SkyColors.Muted, fontSize = 11.sp)
                }
                2 -> {
                    Toggle("Outer Glow", st.glowOn) { set(st.copy(glowOn = it)) }
                    ColorRow("Color", st.glowColor) { colorFor = "glow" }
                    RowSlider("Opacity", "${(st.glowOpacity * 100).roundToInt()}%", st.glowOpacity, 0f..1f) { set(st.copy(glowOn = true, glowOpacity = it)) }
                    RowSlider("Size", "${st.glowSize.roundToInt()}", st.glowSize, 1f..120f) { set(st.copy(glowOn = true, glowSize = it)) }
                }
                3 -> {
                    Toggle("Inner Shadow", st.innerShadowOn) { set(st.copy(innerShadowOn = it)) }
                    ColorRow("Color", st.innerShadowColor) { colorFor = "inner" }
                    RowSlider("Opacity", "${(st.innerShadowOpacity * 100).roundToInt()}%", st.innerShadowOpacity, 0f..1f) { set(st.copy(innerShadowOn = true, innerShadowOpacity = it)) }
                    RowSlider("Distance", "${st.innerShadowDistance.roundToInt()}", st.innerShadowDistance, 0f..60f) { set(st.copy(innerShadowOn = true, innerShadowDistance = it)) }
                    RowSlider("Size", "${st.innerShadowSize.roundToInt()}", st.innerShadowSize, 0f..60f) { set(st.copy(innerShadowOn = true, innerShadowSize = it)) }
                }
                4 -> {
                    Toggle("Bevel & Emboss", st.bevelOn) { set(st.copy(bevelOn = it)) }
                    RowSlider("Depth", "${st.bevelDepth.roundToInt()}", st.bevelDepth, 1f..30f) { set(st.copy(bevelOn = true, bevelDepth = it)) }
                    RowSlider("Soften", "${st.bevelSoften.roundToInt()}", st.bevelSoften, 0f..30f) { set(st.copy(bevelOn = true, bevelSoften = it)) }
                }
                5 -> {
                    Toggle("Color Overlay", st.overlayOn) { set(st.copy(overlayOn = it)) }
                    ColorRow("Color", st.overlayColor) { colorFor = "overlay" }
                    RowSlider("Opacity", "${(st.overlayOpacity * 100).roundToInt()}%", st.overlayOpacity, 0f..1f) { set(st.copy(overlayOn = true, overlayOpacity = it)) }
                }
            }
            colorFor?.let { which ->
                Spacer(Modifier.size(6.dp))
                val current = when (which) {
                    "shadow" -> st.shadowColor; "stroke" -> st.strokeColor; "glow" -> st.glowColor
                    "inner" -> st.innerShadowColor; else -> st.overlayColor
                }
                ColorPanel(current) { c ->
                    set(
                        when (which) {
                            "shadow" -> st.copy(shadowOn = true, shadowColor = c)
                            "stroke" -> st.copy(strokeOn = true, strokeColor = c)
                            "glow" -> st.copy(glowOn = true, glowColor = c)
                            "inner" -> st.copy(innerShadowOn = true, innerShadowColor = c)
                            else -> st.copy(overlayOn = true, overlayColor = c)
                        }
                    )
                }
            }
            Spacer(Modifier.size(6.dp))
            RowSlider("Fill", "${(layer.fill * 100).roundToInt()}%", layer.fill, 0f..1f) { state.setFillLive(layerId, it) }
            Text("Fill fades the layer's pixels but keeps its effects.", color = SkyColors.Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = SkyColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = SkyColors.Accent))
    }
}

@Composable
private fun ColorRow(label: String, color: Int, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(color))
                .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                .clickable(onClick = onClick)
        )
        Text("  tap to change", color = SkyColors.Muted, fontSize = 11.sp)
    }
}
