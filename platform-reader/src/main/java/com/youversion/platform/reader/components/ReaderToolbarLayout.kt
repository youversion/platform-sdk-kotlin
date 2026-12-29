package com.youversion.platform.reader.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Where the reader's toolbars put Play and Search.
 *
 * At [COMPACT_WIDTH] or wider, Play sits beside Search in the top toolbar. Narrower than that, Play goes in the bottom
 * toolbar, or, for a reader without one, takes Search's place in the top toolbar and moves Search to the overflow menu.
 *
 * @property availableWidth The width the reader itself has, which can be narrower than the window.
 * @property hasBottomToolbar Whether the reader has a bottom toolbar.
 * @property showsPlayButton Whether Play shows, enabled or not.
 */
@Immutable
internal data class ReaderToolbarLayout(
    val availableWidth: Dp,
    val hasBottomToolbar: Boolean,
    val showsPlayButton: Boolean,
) {
    /** Whether the reader is too narrow for Play and Search to share the top toolbar. */
    val isCompact: Boolean
        get() = availableWidth < COMPACT_WIDTH

    /** Whether Play shows in the top toolbar. */
    val showsPlayInTopToolbar: Boolean
        get() = showsPlayButton && (!hasBottomToolbar || !isCompact)

    /** Whether Play shows in the bottom toolbar. */
    val showsPlayInBottomToolbar: Boolean
        get() = showsPlayButton && hasBottomToolbar && isCompact

    /** Whether Search is in the overflow menu because Play took its place. */
    val showsSearchInOverflow: Boolean
        get() = showsPlayInTopToolbar && isCompact

    /** Whether Search shows in the top toolbar. */
    val showsSearchInTopToolbar: Boolean
        get() = !showsSearchInOverflow

    companion object {
        /** The width below which the reader is compact. */
        val COMPACT_WIDTH: Dp = 600.dp
    }
}
