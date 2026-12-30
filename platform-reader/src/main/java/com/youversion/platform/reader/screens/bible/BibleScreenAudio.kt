package com.youversion.platform.reader.screens.bible

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.reader.audio.ReadAlongOverlay
import com.youversion.platform.reader.audio.ReaderAudioDrawer
import com.youversion.platform.reader.audio.ReaderAudioToolbarButton
import com.youversion.platform.reader.audio.ReaderLyrics
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.components.PassageSelectionScrollBehavior
import com.youversion.platform.reader.components.rememberIsReducedMotion
import com.youversion.platform.ui.views.BibleTextLayoutState
import kotlinx.coroutines.flow.collect

/** The height of the reader's bottom toolbar, which stays in full below the audio drawer. */
private val PassageToolbarHeight = 56.dp

/** The height the chapter's text keeps above the audio drawer, as long as the drawer gets at least as much. */
private val MinimumChapterHeight = 72.dp

/**
 * Shows both toolbars and keeps them there while it is composed. It resets every later offset too, because a drag on the
 * top toolbar and a fling already settling both move a toolbar without asking whether it can scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeepToolbarsShown(
    topScrollBehavior: TopAppBarScrollBehavior,
    passageSelectionScrollBehavior: PassageSelectionScrollBehavior,
) {
    LaunchedEffect(topScrollBehavior, passageSelectionScrollBehavior) {
        snapshotFlow { topScrollBehavior.state.heightOffset to passageSelectionScrollBehavior.state.heightOffset }
            .collect {
                topScrollBehavior.state.heightOffset = 0f
                passageSelectionScrollBehavior.state.heightOffset = 0f
            }
    }
}

/**
 * Reads the lyrics state itself, so a position tick recomposes only the button and not the toolbar around it.
 *
 * @param onStartAudio Called before a press that opens a session, but not one that expands or collapses the drawer.
 */
@Composable
internal fun ReaderAudioToolbarButtonHost(
    state: () -> ReaderLyricsViewModel.State,
    onAction: (ReaderLyricsViewModel.Action) -> Unit,
    onStartAudio: () -> Unit,
) {
    val lyricsState = state()
    ReaderAudioToolbarButton(
        playButtonState = lyricsState.playButtonState,
        onClick = {
            if (lyricsState.showsOpenButton) onStartAudio()
            onAction(ReaderLyricsViewModel.Action.Open)
        },
        isDrawerActive = lyricsState.isDrawerActive,
        isDrawerExpanded = lyricsState.isDrawerExpanded,
        showsPause = lyricsState.showsPause,
        progressFraction = lyricsState.progressFraction,
        onTogglePlayback = { onAction(ReaderLyricsViewModel.Action.TogglePlayback) },
    )
}

/**
 * Reads the lyrics state itself, so a position tick within a verse recomposes neither the overlay nor the chapter's
 * text.
 */
@Composable
internal fun ReadAlongOverlayHost(
    lyricsState: () -> ReaderLyricsViewModel.State,
    onAction: (ReaderLyricsViewModel.Action) -> Unit,
    chapterReference: BibleReference,
    isVersionRightToLeft: Boolean,
    isDrawerExpanded: Boolean,
    isChapterLoaded: Boolean,
    externalScrollTarget: BibleReference?,
    isScrollPending: Boolean,
    horizontalMargin: Dp,
    leadingItemCount: Int,
    listState: LazyListState,
    layoutState: BibleTextLayoutState,
    modifier: Modifier = Modifier,
) {
    val currentLyricsState by rememberUpdatedState(lyricsState)
    val verse by remember(chapterReference) {
        derivedStateOf { currentLyricsState().readAlongVerse(chapterReference) }
    }
    val seekCount by remember { derivedStateOf { currentLyricsState().seekCount } }
    val isSuspended by remember { derivedStateOf { currentLyricsState().isReadAlongSuspended } }
    ReadAlongOverlay(
        verse = verse,
        seekCount = seekCount,
        chapterReference = chapterReference,
        isVersionRightToLeft = isVersionRightToLeft,
        isDrawerExpanded = isDrawerExpanded,
        horizontalMargin = horizontalMargin,
        listState = listState,
        layoutState = layoutState,
        leadingItemCount = leadingItemCount,
        isChapterLoaded = isChapterLoaded,
        externalScrollTarget = externalScrollTarget,
        isScrollPending = isScrollPending,
        isSuspended = isSuspended,
        onSuspendedChange = { onAction(ReaderLyricsViewModel.Action.SetReadAlongSuspended(it)) },
        modifier = modifier,
    )
}

/**
 * Slides the audio drawer up from behind the toolbar below it, and back down, as [isVisible] changes. With Reduce Motion
 * on it fades instead. It reads the lyrics state itself, so a position tick recomposes only the drawer and not the
 * chapter's text.
 *
 * Place it in a column with the chapter's text, which takes the weight, above the bottom toolbar, so that it is measured
 * first and [maxAudioDrawerHeight] can limit it to its share of the whole column. Where the height is unbounded, as when a
 * parent asks for its intrinsic height, there is nothing to share and no limit applies.
 */
@Composable
internal fun ReaderAudioDrawerHost(
    state: () -> ReaderLyricsViewModel.State,
    isVisible: Boolean,
    onAction: (ReaderLyricsViewModel.Action) -> Unit,
) {
    val isReducedMotion = rememberIsReducedMotion()
    AnimatedVisibility(
        visible = isVisible,
        modifier =
            Modifier.layout { measurable, constraints ->
                val childConstraints =
                    if (constraints.hasBoundedHeight) {
                        val maxHeight = maxAudioDrawerHeight(constraints.maxHeight.toDp()).roundToPx()
                        constraints.copy(maxHeight = maxHeight.coerceIn(constraints.minHeight, constraints.maxHeight))
                    } else {
                        constraints
                    }
                val placeable = measurable.measure(childConstraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        enter = if (isReducedMotion) fadeIn() else expandVertically(expandFrom = Alignment.Top),
        exit = if (isReducedMotion) fadeOut() else shrinkVertically(shrinkTowards = Alignment.Top),
    ) {
        ReaderAudioDrawer(state = state(), onAction = onAction)
    }
}

/**
 * The most height the audio drawer may take of [readerHeight], the height the chapter's text, the drawer, and the bottom
 * toolbar share.
 *
 * The toolbar keeps its full height and the text keeps [MinimumChapterHeight]. When that would leave the drawer less
 * than the text, the two split what the toolbar leaves.
 */
internal fun maxAudioDrawerHeight(readerHeight: Dp): Dp {
    val sharedHeight = (readerHeight - PassageToolbarHeight).coerceAtLeast(0.dp)
    return maxOf(sharedHeight / 2, sharedHeight - MinimumChapterHeight)
}

/** Shows Lyrics over the reader. Reads the lyrics state itself so a position tick stays inside Lyrics. */
@Composable
internal fun ReaderLyricsHost(
    state: () -> ReaderLyricsViewModel.State,
    onAction: (ReaderLyricsViewModel.Action) -> Unit,
) {
    ReaderLyrics(
        state = state(),
        onAction = onAction,
    )
}

/** Hides reader content behind an open Lyrics overlay from focus and TalkBack. */
internal fun Modifier.unreachableBehindLyrics(isLyricsOpen: Boolean): Modifier =
    if (isLyricsOpen) {
        clearAndSetSemantics {}.focusProperties { canFocus = false }
    } else {
        this
    }
