package com.skylight.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Color as AColor

@Composable
fun BarIcon(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    selected: Boolean = false,
    tint: Color = SkyColors.Text,
    size: Dp = 40.dp,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.22f) else Color.Transparent),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = when {
                !enabled -> SkyColors.Muted.copy(alpha = 0.35f)
                selected -> SkyColors.Accent
                else -> tint
            },
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Small labeled slider for the options bar. */
@Composable
fun MiniSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    width: Dp = 132.dp,
    onFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.width(width).padding(horizontal = 6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = SkyColors.Muted, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text(valueText, color = SkyColors.Text, fontSize = 11.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.height(26.dp),
            colors = sliderColors(),
        )
    }
}

/** Full-width labeled slider used in sheets. */
@Composable
fun RowSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.weight(1f).height(30.dp),
            colors = sliderColors(),
        )
        Text(valueText, color = SkyColors.Text, fontSize = 12.sp, modifier = Modifier.width(46.dp).padding(start = 6.dp))
    }
}

@Composable
fun sliderColors() = SliderDefaults.colors(
    thumbColor = SkyColors.Text,
    activeTrackColor = SkyColors.Accent,
    inactiveTrackColor = SkyColors.PanelHigh,
)

@Composable
fun Chip(
    text: String,
    selected: Boolean = false,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val fg = when {
        !enabled -> SkyColors.Muted.copy(alpha = 0.4f)
        selected -> SkyColors.Accent
        danger -> SkyColors.Danger
        else -> SkyColors.Text
    }
    Row(
        Modifier
            .padding(horizontal = 3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) SkyColors.Accent.copy(alpha = 0.2f) else SkyColors.PanelHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = fg, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun SheetTitle(title: String, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = SkyColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

val swatchColors = listOf(
    0xFF000000, 0xFFFFFFFF, 0xFF8A93A3, 0xFFE63946, 0xFFFF7F11, 0xFFFFB703,
    0xFFFFE66D, 0xFF06D6A0, 0xFF2A9D8F, 0xFF31A8FF, 0xFF219EBC, 0xFF002D72,
    0xFF7B2CBF, 0xFFFF70A6, 0xFF8B5E3C, 0xFFFF5910,
).map { it.toInt() }

/** Swatches plus hue / saturation / brightness sliders. */
@Composable
fun ColorPicker(color: Int, onChange: (Int) -> Unit) {
    val hsv = remember(color) { FloatArray(3).also { AColor.colorToHSV(color, it) } }
    Column {
        swatchColors.chunked(8).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { c ->
                    val sel = (c or 0xFF000000.toInt()) == (color or 0xFF000000.toInt())
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(if (sel) 3.dp else 1.dp, if (sel) SkyColors.Accent else Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable { onChange(c) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        GradientSlider(
            "Hue", hsv[0] / 360f,
            Brush.horizontalGradient((0..6).map { Color(AColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }),
        ) { onChange(AColor.HSVToColor(floatArrayOf(it * 360f, hsv[1].coerceAtLeast(0.05f), hsv[2].coerceAtLeast(0.05f)))) }
        GradientSlider(
            "Saturation", hsv[1],
            Brush.horizontalGradient(
                listOf(
                    Color(AColor.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2]))),
                    Color(AColor.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2]))),
                )
            ),
        ) { onChange(AColor.HSVToColor(floatArrayOf(hsv[0], it, hsv[2]))) }
        GradientSlider(
            "Brightness", hsv[2],
            Brush.horizontalGradient(listOf(Color.Black, Color(AColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f))))),
        ) { onChange(AColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], it))) }
        Text(
            "#%06X".format(color and 0xFFFFFF),
            color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun GradientSlider(label: String, value: Float, brush: Brush, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 1.dp)) {
        Text(label, color = SkyColors.Muted, fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(brush)
            )
            Slider(
                value = value.coerceIn(0f, 1f),
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth().height(30.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
            )
        }
    }
}
