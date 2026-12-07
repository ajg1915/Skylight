package com.skylight.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.skylight.editor.FontChoice
import com.skylight.editor.TextSpec

/** Add or edit a text layer. [initial] carries the position. */
@Composable
fun TextDialog(initial: TextSpec, isNew: Boolean, onDismiss: () -> Unit, onDone: (TextSpec) -> Unit) {
    var spec by remember { mutableStateOf(initial) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SkyColors.Panel)
                .padding(14.dp)
        ) {
            SheetTitle(if (isNew) "Add text" else "Edit text")
            OutlinedTextField(
                value = spec.text,
                onValueChange = { spec = spec.copy(text = it) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
                placeholder = { Text("Type something") },
            )
            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text("Font", color = SkyColors.Muted, fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                    FontChoice.entries.forEach { f ->
                        val sel = spec.font == f
                        Box(
                            Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) SkyColors.Accent.copy(alpha = 0.22f) else SkyColors.PanelHigh)
                                .clickable { spec = spec.copy(font = f) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                f.label,
                                color = if (sel) SkyColors.Accent else SkyColors.Text,
                                fontSize = 14.sp,
                                fontFamily = when (f.family) {
                                    "serif" -> FontFamily.Serif
                                    "monospace" -> FontFamily.Monospace
                                    "cursive" -> FontFamily.Cursive
                                    else -> FontFamily.SansSerif
                                },
                                fontWeight = if (f.bold || f == FontChoice.Black) FontWeight.Black else FontWeight.Normal,
                            )
                        }
                    }
                }
                RowSlider("Size", spec.size.toInt().toString(), spec.size, 16f..420f) { spec = spec.copy(size = it) }

                Text("Color", color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                SwatchRow(spec.color) { spec = spec.copy(color = it) }

                RowSlider("Outline", spec.strokeWidth.toInt().toString(), spec.strokeWidth, 0f..40f) { spec = spec.copy(strokeWidth = it) }
                if (spec.strokeWidth > 0f) {
                    Text("Outline color", color = SkyColors.Muted, fontSize = 12.sp)
                    SwatchRow(spec.strokeColor) { spec = spec.copy(strokeColor = it) }
                }

                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip("Shadow", selected = spec.shadow) { spec = spec.copy(shadow = !spec.shadow) }
                    Spacer(Modifier.size(8.dp))
                    Chip("Left", selected = spec.align == 0) { spec = spec.copy(align = 0) }
                    Chip("Center", selected = spec.align == 1) { spec = spec.copy(align = 1) }
                    Chip("Right", selected = spec.align == 2) { spec = spec.copy(align = 2) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = SkyColors.Text) }
                Button(
                    onClick = { onDone(spec) },
                    enabled = spec.text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Accent),
                ) { Text(if (isNew) "Add" else "Update") }
            }
        }
    }
}

@Composable
private fun SwatchRow(color: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
        swatchColors.forEach { c ->
            val sel = (c or 0xFF000000.toInt()) == (color or 0xFF000000.toInt())
            Box(
                Modifier
                    .padding(end = 6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(if (sel) 3.dp else 1.dp, if (sel) SkyColors.Accent else Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}
