package com.skylight.editor.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Color as AColor

/** Saved swatches, kept on the phone. */
object SwatchStore {
    private const val PREFS = "skylight"
    private const val KEY = "saved_swatches"

    fun load(context: Context): List<Int> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "")
            .orEmpty().split(',').mapNotNull { it.toLongOrNull()?.toInt() }

    fun save(context: Context, list: List<Int>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, list.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() }).apply()
    }
}

/** Photoshop-style Color panel (big square + hue strip) with a Swatches tab. */
@Composable
fun ColorPanel(color: Int, onChange: (Int) -> Unit) {
    var tab by remember { mutableStateOf(0) }
    Column {
        Row(Modifier.padding(bottom = 8.dp)) {
            Chip("Color", selected = tab == 0) { tab = 0 }
            Chip("Swatches", selected = tab == 1) { tab = 1 }
        }
        if (tab == 0) ColorSquare(color, onChange) else Swatches(color, onChange)
    }
}

@Composable
private fun ColorSquare(color: Int, onChange: (Int) -> Unit) {
    val hsvNow = remember(color) { FloatArray(3).also { AColor.colorToHSV(color, it) } }
    // Keep hue even when the color goes gray/black, so the square doesn't jump.
    var hue by remember { mutableFloatStateOf(hsvNow[0]) }
    LaunchedEffect(color) { if (hsvNow[1] > 0.02f && hsvNow[2] > 0.02f) hue = hsvNow[0] }
    val sat = hsvNow[1]
    val value = hsvNow[2]
    val hueColor = Color(AColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))

    fun emit(h: Float, s: Float, v: Float) {
        onChange(AColor.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))
    }

    Row(Modifier.fillMaxWidth().height(170.dp)) {
        // Saturation (x) / brightness (y) square
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.horizontalGradient(listOf(Color.White, hueColor)))
        ) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .pointerInput(hue) {
                        fun pick(p: Offset) = emit(hue, p.x / size.width, 1f - p.y / size.height)
                        detectTapGestures { pick(it) }
                    }
                    .pointerInput(hue) {
                        detectDragGestures(onDragStart = { p ->
                            emit(hue, p.x / size.width, 1f - p.y / size.height)
                        }) { change, _ ->
                            val p = change.position
                            emit(hue, p.x / size.width, 1f - p.y / size.height)
                        }
                    }
            ) {
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val c = Offset(sat * size.width, (1f - value) * size.height)
                drawCircle(Color.Black, 9.dp.toPx(), c, style = Stroke(3.dp.toPx()))
                drawCircle(Color.White, 9.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
            }
        }
        Spacer(Modifier.width(10.dp))
        // Hue strip
        Canvas(
            Modifier
                .width(28.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(4.dp))
                .pointerInput(sat, value) {
                    detectTapGestures { p ->
                        hue = (p.y / size.height * 360f).coerceIn(0f, 359.9f)
                        emit(hue, sat.coerceAtLeast(0.05f), value.coerceAtLeast(0.05f))
                    }
                }
                .pointerInput(sat, value) {
                    detectDragGestures { change, _ ->
                        hue = (change.position.y / size.height * 360f).coerceIn(0f, 359.9f)
                        emit(hue, sat.coerceAtLeast(0.05f), value.coerceAtLeast(0.05f))
                    }
                }
        ) {
            drawRect(Brush.verticalGradient((0..6).map { Color(AColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }))
            val y = hue / 360f * size.height
            drawRect(Color.White, topLeft = Offset(0f, y - 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
        }
    }

    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 54.dp, height = 40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(color))
                .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
        )
        Spacer(Modifier.width(10.dp))
        var hex by remember(color) { mutableStateOf("%06X".format(color and 0xFFFFFF)) }
        OutlinedTextField(
            value = hex,
            onValueChange = { v ->
                val clean = v.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                hex = clean
                if (clean.length == 6) onChange(0xFF000000.toInt() or clean.toInt(16))
            },
            prefix = { Text("#") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
            modifier = Modifier.width(150.dp),
        )
    }
}

@Composable
private fun Swatches(color: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    var saved by remember { mutableStateOf(SwatchStore.load(context)) }

    Text("Saved", color = SkyColors.Muted, fontSize = 12.sp)
    Text("Tap + to save the current color. Long-press a saved color to remove it.", color = SkyColors.Muted, fontSize = 10.sp)
    Spacer(Modifier.height(6.dp))
    LazyVerticalGrid(
        columns = GridCells.Adaptive(36.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.heightIn(max = 96.dp),
    ) {
        item {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SkyColors.PanelHigh)
                    .clickable {
                        val c = color or 0xFF000000.toInt()
                        if (c !in saved) {
                            saved = saved + c
                            SwatchStore.save(context, saved)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { androidx.compose.material3.Icon(Icons.Outlined.Add, "Save color", tint = SkyColors.Text) }
        }
        items(saved) { c ->
            SwatchBox(c, selected = sameColor(c, color), onTap = { onChange(c) }, onLongPress = {
                saved = saved - c
                SwatchStore.save(context, saved)
            })
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("Default", color = SkyColors.Muted, fontSize = 12.sp)
    Spacer(Modifier.height(6.dp))
    val defaults = remember {
        swatchColors + listOf(
            0xFF7F1D1D, 0xFFB45309, 0xFF15803D, 0xFF1D4ED8, 0xFF6D28D9, 0xFFBE185D, 0xFF374151, 0xFFD1D5DB,
            0xFFFCA5A5, 0xFFFDE68A, 0xFFA7F3D0, 0xFFBFDBFE, 0xFFDDD6FE, 0xFFFBCFE8, 0xFF9CA3AF, 0xFF4B5563,
        ).map { it.toInt() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(36.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.heightIn(max = 170.dp),
    ) {
        items(defaults) { c -> SwatchBox(c, selected = sameColor(c, color), onTap = { onChange(c) }, onLongPress = {}) }
    }
}

private fun sameColor(a: Int, b: Int) = (a or 0xFF000000.toInt()) == (b or 0xFF000000.toInt())

@Composable
private fun SwatchBox(c: Int, selected: Boolean, onTap: () -> Unit, onLongPress: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(c))
            .border(if (selected) 3.dp else 1.dp, if (selected) SkyColors.Accent else Color.White.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
            .pointerInput(c) { detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() }) }
    )
}
