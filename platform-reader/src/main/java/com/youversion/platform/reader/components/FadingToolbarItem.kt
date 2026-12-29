package com.youversion.platform.reader.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

private const val TOOLBAR_TRANSITION_MILLISECONDS = 200

/** How the reader's toolbars animate an item in and out, which is at once with Reduce Motion on. */
@Composable
internal fun <T> toolbarTransitionSpec(): FiniteAnimationSpec<T> =
    if (rememberIsReducedMotion()) snap() else tween(TOOLBAR_TRANSITION_MILLISECONDS)

/** Fades [content] in and out as [isVisible] changes. It keeps its space until it has faded out. */
@Composable
internal fun FadingToolbarItem(
    isVisible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = isVisible,
        modifier = modifier,
        enter = fadeIn(toolbarTransitionSpec()),
        exit = fadeOut(toolbarTransitionSpec()),
    ) {
        content()
    }
}
