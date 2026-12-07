package com.skylight.editor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SkyColors {
    val Bg = Color(0xFF0F1115)
    val Panel = Color(0xFF1A1D24)
    val PanelHigh = Color(0xFF252A33)
    val Accent = Color(0xFF8ECAE6)
    val Sun = Color(0xFFFFB703)
    val Text = Color(0xFFE8ECF2)
    val Muted = Color(0xFF8A93A3)
}

@Composable
fun SkylightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SkyColors.Accent,
            onPrimary = Color(0xFF0B1B26),
            secondary = SkyColors.Sun,
            background = SkyColors.Bg,
            surface = SkyColors.Panel,
            surfaceVariant = SkyColors.PanelHigh,
            onBackground = SkyColors.Text,
            onSurface = SkyColors.Text,
            onSurfaceVariant = SkyColors.Muted,
        ),
        content = content,
    )
}
