package com.youversion.platform.reader.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Which of the reader's toolbars Play goes in.
 *
 * At [COMPACT_WIDTH] or wider, Play sits beside Search in the top toolbar. Narrower than that, it goes in the bottom
 * toolbar.
 *
 * @property availableWidth The width the reader itself has, which can be narrower than the window.
 * @property showsPlayButton Whether Play shows, enabled or not.
 */
@Immutable
internal data class ReaderToolbarLayout(
    val availableWidth: Dp,
    val showsPlayButton: Boolean,
) {
    /** Whether the reader is too narrow for Play and Search to share the top toolbar. */
    val isCompact: Boolean
        get() = availableWidth < COMPACT_WIDTH

    /** Whether Play shows in the top toolbar. */
    val showsPlayInTopToolbar: Boolean
        get() = showsPlayButton && !isCompact

    /** Whether Play shows in the bottom toolbar. */
    val showsPlayInBottomToolbar: Boolean
        get() = showsPlayButton && isCompact

    companion object {
        /** The width below which the reader is compact. */
        val COMPACT_WIDTH: Dp = 600.dp
    }
}
