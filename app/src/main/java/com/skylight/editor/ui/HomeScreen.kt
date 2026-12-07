package com.skylight.editor.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush as GBrush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.EditorState
import com.skylight.editor.ImageIO
import com.skylight.editor.Template
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class CanvasPreset(val label: String, val w: Int, val h: Int)

private val presets = listOf(
    CanvasPreset("Story 9:16", 1080, 1920),
    CanvasPreset("Square", 1080, 1080),
    CanvasPreset("Post 4:5", 1080, 1350),
    CanvasPreset("Wide 16:9", 1920, 1080),
)

@Composable
fun HomeScreen(onOpen: (EditorState) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        loading = true
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { runCatching { ImageIO.load(context, uri) }.getOrNull() }
            loading = false
            if (bmp == null) {
                Toast.makeText(context, "Couldn't open that image", Toast.LENGTH_SHORT).show()
            } else {
                onOpen(EditorState.fromImage(bmp))
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(SkyColors.Bg)
            .safeDrawingPadding()
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Spacer(Modifier.height(24.dp))
            Text("Skylight", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = SkyColors.Text)
            Text("Create with your fingers.", fontSize = 15.sp, color = SkyColors.Muted)
            Spacer(Modifier.height(28.dp))

            BigAction(
                icon = Icons.Outlined.AddPhotoAlternate,
                title = "Open from gallery",
                subtitle = "Edit a photo with layers and brushes",
                accent = SkyColors.Accent,
                onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
            Spacer(Modifier.height(12.dp))
            BigAction(
                icon = Icons.Outlined.Movie,
                title = "New video",
                subtitle = "Coming in Stage 2",
                accent = SkyColors.Muted,
                enabled = false,
                onClick = {},
            )

            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Brush, null, tint = SkyColors.Sun, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("New blank canvas", color = SkyColors.Text, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                presets.forEach { p ->
                    PresetTile(p, Modifier.weight(1f)) { onOpen(EditorState.blank(p.w, p.h)) }
                }
            }

            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Dashboard, null, tint = SkyColors.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Templates", color = SkyColors.Text, fontWeight = FontWeight.SemiBold)
            }
            Text("Every piece is its own layer. Tap text with the Type tool to change it.", color = SkyColors.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Template.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { t ->
                        TemplateTile(t, Modifier.weight(1f)) {
                            loading = true
                            scope.launch {
                                val st = withContext(Dispatchers.Default) { t.build() }
                                loading = false
                                onOpen(st)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(24.dp))
        }

        if (loading) {
            Box(
                Modifier.fillMaxSize().background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
        }
    }
}

@Composable
private fun BigAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SkyColors.Panel)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = accent) }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = if (enabled) SkyColors.Text else SkyColors.Muted, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(subtitle, color = SkyColors.Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun PresetTile(p: CanvasPreset, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(SkyColors.Panel)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .height(if (p.h >= p.w) 40.dp else (40f * p.h / p.w).dp)
                    .aspectRatio(p.w.toFloat() / p.h)
                    .clip(RoundedCornerShape(4.dp))
                    .background(GBrush.linearGradient(listOf(SkyColors.Accent, SkyColors.Sun)))
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(p.label, color = SkyColors.Text, fontSize = 11.sp)
    }
}

@Composable
private fun TemplateTile(t: Template, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(SkyColors.Panel)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(86.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .height(if (t.h >= t.w) 86.dp else (86f * t.h / t.w).coerceAtLeast(40f).dp)
                    .aspectRatio(t.w.toFloat() / t.h)
                    .clip(RoundedCornerShape(6.dp))
                    .background(GBrush.linearGradient(listOf(Color(t.c1), Color(t.c2)))),
                contentAlignment = Alignment.Center,
            ) {
                Text("Aa", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(t.label, color = SkyColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("${t.w} × ${t.h}", color = SkyColors.Muted, fontSize = 11.sp)
    }
}
