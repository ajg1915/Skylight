package com.skylight.editor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Photoshop-style dark grays with Photoshop blue as the accent. */
object SkyColors {
    val Bg = Color(0xFF1E1E1E)
    val Workspace = Color(0xFF141414)
    val Panel = Color(0xFF2B2B2B)
    val PanelHigh = Color(0xFF3A3A3A)
    val Divider = Color(0xFF444444)
    val Accent = Color(0xFF31A8FF)
    val Sun = Color(0xFFFFB703)
    val Text = Color(0xFFE6E6E6)
    val Muted = Color(0xFF9A9A9A)
    val Danger = Color(0xFFFF6B6B)
}

@Composable
fun SkylightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SkyColors.Accent,
            onPrimary = Color(0xFF00243D),
            secondary = SkyColors.Sun,
            background = SkyColors.Bg,
            surface = SkyColors.Panel,
            surfaceVariant = SkyColors.PanelHigh,
            surfaceContainerHigh = SkyColors.Panel,
            onBackground = SkyColors.Text,
            onSurface = SkyColors.Text,
            onSurfaceVariant = SkyColors.Muted,
            outline = SkyColors.Divider,
        ),
        content = content,
    )
}
