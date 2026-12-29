package com.youversion.platform.reader.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderToolbarLayoutTest {
    private fun places(
        availableWidth: Dp,
        hasBottomToolbar: Boolean,
        showsPlayButton: Boolean,
    ): Places {
        val layout = ReaderToolbarLayout(availableWidth, hasBottomToolbar, showsPlayButton)
        return Places(
            hasPlayOnTop = layout.showsPlayInTopToolbar,
            hasPlayOnBottom = layout.showsPlayInBottomToolbar,
            hasSearchOnTop = layout.showsSearchInTopToolbar,
            hasSearchInOverflow = layout.showsSearchInOverflow,
        )
    }

    @Test
    fun `at 600 dp or wider Play sits beside Search on top, with or without a bottom toolbar`() {
        listOf(600.dp, 1_280.dp).forEach { width ->
            listOf(true, false).forEach { hasBottomToolbar ->
                assertEquals(
                    Places(hasPlayOnTop = true, hasSearchOnTop = true),
                    places(width, hasBottomToolbar, showsPlayButton = true),
                )
                assertEquals(
                    Places(hasSearchOnTop = true),
                    places(width, hasBottomToolbar, showsPlayButton = false),
                )
            }
        }
    }

    @Test
    fun `below 600 dp with only a top toolbar, Play takes the place of Search, which moves to the overflow`() {
        assertEquals(
            Places(hasPlayOnTop = true, hasSearchInOverflow = true),
            places(599.dp, hasBottomToolbar = false, showsPlayButton = true),
        )
        assertEquals(
            Places(hasSearchOnTop = true),
            places(599.dp, hasBottomToolbar = false, showsPlayButton = false),
        )
    }

    @Test
    fun `below 600 dp with a bottom toolbar, Play goes there and Search stays on top`() {
        assertEquals(
            Places(hasPlayOnBottom = true, hasSearchOnTop = true),
            places(599.dp, hasBottomToolbar = true, showsPlayButton = true),
        )
        assertEquals(
            Places(hasSearchOnTop = true),
            places(599.dp, hasBottomToolbar = true, showsPlayButton = false),
        )
    }

    private data class Places(
        val hasPlayOnTop: Boolean = false,
        val hasPlayOnBottom: Boolean = false,
        val hasSearchOnTop: Boolean = false,
        val hasSearchInOverflow: Boolean = false,
    )
}
