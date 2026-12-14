package com.youversion.platform.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The Play glyph of Bible audio buttons. Tint it; its fill is a placeholder. */
internal val AudioPlayIcon: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector
        .Builder(
            name = "AudioPlayIcon",
            defaultWidth = 25.dp,
            defaultHeight = 24.dp,
            viewportWidth = 100f,
            viewportHeight = 96f,
        ).addPath(
            pathData =
                addPathNodes(
                    "M39.811 20.146L78.133 44.672C80.5623 46.1744 80.5623 49.8256 78.133 51.328L39.81 75.854" +
                        "C37.041 77.626 33.332 75.721 33.332 72.526V23.474C33.332 20.279 37.043 18.374 39.811 20.146Z",
                ),
            fill = SolidColor(Color(0xFF121212)),
        ).build()
}
