package com.youversion.platform.reader.components

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderToolbarLayoutTest {
    @Test
    fun `at 600 dp or wider Play goes in the top toolbar`() {
        listOf(600.dp, 1_280.dp).forEach { width ->
            val layout = ReaderToolbarLayout(availableWidth = width, showsPlayButton = true)

            assertFalse(layout.isCompact, "$width")
            assertTrue(layout.showsPlayInTopToolbar, "$width")
            assertFalse(layout.showsPlayInBottomToolbar, "$width")
        }
    }

    @Test
    fun `below 600 dp Play goes in the bottom toolbar`() {
        val layout = ReaderToolbarLayout(availableWidth = 599.dp, showsPlayButton = true)

        assertTrue(layout.isCompact)
        assertFalse(layout.showsPlayInTopToolbar)
        assertTrue(layout.showsPlayInBottomToolbar)
    }

    @Test
    fun `without a Play button neither toolbar shows it`() {
        listOf(599.dp, 600.dp).forEach { width ->
            val layout = ReaderToolbarLayout(availableWidth = width, showsPlayButton = false)

            assertEquals(listOf(false, false), listOf(layout.showsPlayInTopToolbar, layout.showsPlayInBottomToolbar))
        }
    }
}
