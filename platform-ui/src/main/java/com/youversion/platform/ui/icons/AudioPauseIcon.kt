package com.youversion.platform.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The Pause glyph of Bible audio buttons. Tint it; its fill is a placeholder. */
internal val AudioPauseIcon: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector
        .Builder(
            name = "AudioPauseIcon",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 40f,
            viewportHeight = 40f,
        ).addPath(
            pathData =
                addPathNodes(
                    "M24.6143 29.25C23.3089 29.25 22.25 28.1911 22.25 26.8857L22.25 12.4473" +
                        "C22.2503 11.1421 23.309 10.084 24.6143 10.084L25.6367 10.084" +
                        "C26.9418 10.0842 27.9997 11.1422 28 12.4473L28 26.8857" +
                        "C28 28.191 26.942 29.2498 25.6367 29.25L24.6143 29.25Z" +
                        "M15.0312 29.25C13.7259 29.25 12.667 28.1911 12.667 26.8857L12.667 12.4473" +
                        "C12.6673 11.1421 13.726 10.084 15.0313 10.084L16.0537 10.084" +
                        "C17.3589 10.0841 18.4167 11.1422 18.417 12.4473L18.417 26.8857" +
                        "C18.417 28.1911 17.359 29.2499 16.0537 29.25L15.0312 29.25Z",
                ),
            fill = SolidColor(Color(0xFF121212)),
        ).build()
}
