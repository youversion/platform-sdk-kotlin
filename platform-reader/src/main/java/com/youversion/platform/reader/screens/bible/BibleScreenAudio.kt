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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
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

/** Reads the lyrics state itself, so a position tick recomposes only the button and not the toolbar around it. */
@Composable
internal fun ReaderAudioToolbarButtonHost(
    state: () -> ReaderLyricsViewModel.State,
    onAction: (ReaderLyricsViewModel.Action) -> Unit,
) {
    val lyricsState = state()
    ReaderAudioToolbarButton(
        playButtonState = lyricsState.playButtonState,
        onClick = { onAction(ReaderLyricsViewModel.Action.Open) },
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
    chapterReference: BibleReference,
    isVersionRightToLeft: Boolean,
    isDrawerExpanded: Boolean,
    isChapterLoaded: Boolean,
    externalScrollTarget: BibleReference?,
    hasExternalFocus: Boolean,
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
    val isDrawerActive by remember { derivedStateOf { currentLyricsState().isDrawerActive } }
    ReadAlongOverlay(
        verse = verse,
        seekCount = seekCount,
        chapterReference = chapterReference,
        isVersionRightToLeft = isVersionRightToLeft,
        isDrawerActive = isDrawerActive,
        isDrawerExpanded = isDrawerExpanded,
        horizontalMargin = horizontalMargin,
        listState = listState,
        layoutState = layoutState,
        leadingItemCount = leadingItemCount,
        isChapterLoaded = isChapterLoaded,
        externalScrollTarget = externalScrollTarget,
        hasExternalFocus = hasExternalFocus,
        isScrollPending = isScrollPending,
        modifier = modifier,
    )
}

/**
 * Slides the audio drawer up from behind the toolbar below it, and back down, as [isVisible] changes. With Reduce Motion
 * on it fades instead. It reads the lyrics state itself, so a position tick recomposes only the drawer and not the
 * chapter's text.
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
        enter = if (isReducedMotion) fadeIn() else expandVertically(expandFrom = Alignment.Top),
        exit = if (isReducedMotion) fadeOut() else shrinkVertically(shrinkTowards = Alignment.Top),
    ) {
        ReaderAudioDrawer(state = state(), onAction = onAction)
    }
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
