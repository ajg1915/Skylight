package com.skylight.editor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.EditorState
import com.skylight.editor.ImageIO
import com.skylight.editor.Library
import com.skylight.editor.TextSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Libraries panel: graphics, text styles and colors saved on this phone,
 * reusable in every project. Tap to use, long-press to delete.
 */
@Composable
fun LibraryPanel(
    state: EditorState,
    modifier: Modifier,
    busy: (suspend () -> Unit) -> Unit,
    onNewText: (TextSpec) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lib = remember { Library(context) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    fun refresh() { version++ }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                ImageIO.load(context, uri)?.let { lib.addGraphic(it, "Imported"); true } ?: false
            }
            state.message = if (ok) "Added to Library" else "Couldn't open that image"
            refresh()
        }
    }

    Column(
        modifier
            .width(286.dp)
            .fillMaxHeight()
            .background(SkyColors.Panel)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Library", color = SkyColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            BarIcon(Icons.Outlined.Close, "Close", size = 32.dp, onClick = onClose)
        }
        Row(Modifier.padding(vertical = 6.dp)) {
            Chip("Graphics", selected = tab == 0) { tab = 0 }
            Chip("Text", selected = tab == 1) { tab = 1 }
            Chip("Colors", selected = tab == 2) { tab = 2 }
        }
        Text("Tap to use. Long-press to delete.", color = SkyColors.Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 6.dp))

        when (tab) {
            0 -> {
                Row {
                    Chip("Add layer", icon = Icons.Outlined.Add) {
                        scope.launch {
                            val bmp = withContext(Dispatchers.Default) { state.activeLayerGraphic() }
                            if (bmp == null) {
                                state.message = "Pick a layer with pixels to save"
                            } else {
                                withContext(Dispatchers.IO) { lib.addGraphic(bmp, state.activeLayer?.name ?: "Graphic") }
                                state.message = "Saved to Library"
                                refresh()
                            }
                        }
                    }
                    Chip("Import", icon = Icons.Outlined.AddPhotoAlternate) {
                        importer.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                Spacer(Modifier.height(8.dp))
                val graphics = remember(version) { lib.graphics() }
                if (graphics.isEmpty()) {
                    Text("No graphics yet. Save a logo or design layer here to reuse it anywhere.", color = SkyColors.Muted, fontSize = 12.sp)
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(graphics, key = { it.file.name }) { g ->
                        val thumb = remember(g.file.name) { lib.thumbnail(g)?.asImageBitmap() }
                        Column(
                            Modifier.pointerInput(g.file.name) {
                                detectTapGestures(
                                    onTap = {
                                        busy {
                                            val bmp = lib.loadGraphic(g)
                                            if (bmp != null) state.placeImage(bmp, g.name)
                                        }
                                    },
                                    onLongPress = { lib.deleteGraphic(g); refresh() },
                                )
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFCFCFCF)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (thumb != null) Image(thumb, g.name, contentScale = ContentScale.Fit, modifier = Modifier.padding(4.dp))
                            }
                            Text(g.name, color = SkyColors.Muted, fontSize = 9.sp, maxLines = 1)
                        }
                    }
                }
            }
            1 -> {
                Chip("Save style from text layer", icon = Icons.Outlined.Add) {
                    val spec = state.activeLayer?.text
                    if (spec == null) {
                        state.message = "Select a text layer first"
                    } else {
                        lib.addTextStyle("${spec.font.label} ${spec.size.toInt()}", spec)
                        state.message = "Text style saved"
                        refresh()
                    }
                }
                Spacer(Modifier.height(8.dp))
                val styles = remember(version) { lib.textStyles() }
                if (styles.isEmpty()) {
                    Text("No text styles yet. Style a text layer, then save it here.", color = SkyColors.Muted, fontSize = 12.sp)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(styles) { i, s ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SkyColors.PanelHigh)
                                .pointerInput(i, version) {
                                    detectTapGestures(
                                        onTap = {
                                            if (!state.applyTextStyle(s.spec)) {
                                                onNewText(s.spec.copy(text = "", x = state.width / 2f, y = state.height / 2f))
                                            }
                                        },
                                        onLongPress = { lib.deleteTextStyle(i); refresh() },
                                    )
                                }
                                .padding(10.dp)
                        ) {
                            Column {
                                Text(
                                    "Aa Text",
                                    color = Color(s.spec.color),
                                    fontSize = 22.sp,
                                    fontWeight = if (s.spec.font.bold || s.spec.font.family.contains("black")) FontWeight.Black else FontWeight.Normal,
                                    fontFamily = when (s.spec.font.family) {
                                        "serif" -> FontFamily.Serif
                                        "monospace" -> FontFamily.Monospace
                                        "cursive" -> FontFamily.Cursive
                                        else -> FontFamily.SansSerif
                                    },
                                )
                                Text(s.name, color = SkyColors.Muted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
            else -> {
                var colors by remember(version) { mutableStateOf(lib.colors()) }
                Chip("Add foreground color", icon = Icons.Outlined.Add) {
                    val c = state.fgColor or 0xFF000000.toInt()
                    if (c !in colors) { colors = colors + c; lib.setColors(colors) }
                }
                Spacer(Modifier.height(8.dp))
                if (colors.isEmpty()) Text("No colors yet. Save your brand colors here.", color = SkyColors.Muted, fontSize = 12.sp)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(40.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(colors) { c ->
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(c))
                                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                .pointerInput(c) {
                                    detectTapGestures(
                                        onTap = { state.fgColor = c },
                                        onLongPress = { colors = colors - c; lib.setColors(colors) },
                                    )
                                }
                        )
                    }
                }
            }
        }
    }
}
