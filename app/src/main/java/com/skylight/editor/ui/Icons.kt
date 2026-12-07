package com.skylight.editor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** A proper pink-block eraser icon (Material has none in the extended set). */
val EraserIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Eraser",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        // Slanted eraser block with a separated tip, sitting on a base line.
        pathData = addPathNodes(
            "M15.14,3c-0.51,0 -1.02,0.2 -1.41,0.59L2.59,14.73c-0.78,0.77 -0.78,2.04 0,2.83L5.03,20h7.66" +
                "l8.72,-8.73c0.79,-0.77 0.79,-2.03 0,-2.83l-4.85,-4.85C16.17,3.2 15.65,3 15.14,3z" +
                "M6.08,18L4,15.92l5.54,-5.54l4.08,4.08L10.08,18H6.08z" +
                "M17,18l-2,2h7v-2H17z"
        ),
        fill = SolidColor(Color.Black),
    ).build()
}
