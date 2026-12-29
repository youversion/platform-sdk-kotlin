package com.youversion.platform.reader.audio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.reader.components.rememberIsReducedMotion
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.R as UiR

private const val VERSE_TRANSITION_MILLIS = 300

/**
 * The reader's Lyrics overlay: the verse playing, large, over the controls for the chapter's audio.
 *
 * It shows only while [state] has `isLyricsOpen == true`. Back closes it and stops its audio, after first dismissing
 * any open sheet or menu. The screen that shows it ends the session with [ReleaseOnLeave].
 *
 * [onTextComposition] is called each time the verse text composes, so a test can count how often it does.
 */
@Composable
internal fun ReaderLyrics(
    state: ReaderLyricsViewModel.State,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
    onTextComposition: () -> Unit = {},
) {
    val active = state.phase as? ReaderLyricsPhase.Active ?: return
    if (!state.isLyricsOpen) return
    val recording = active.recording

    BackHandler { onAction(Action.Back) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.readerColorScheme.readerCanvasPrimaryColor)
                .pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown() }
                }.windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AudioIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                label = stringResource(UiR.string.back),
                onClick = { onAction(Action.Back) },
            )
            if (state.showsAttributionButton && recording != null) AttributionButton(recording = recording)
        }
        ReaderLyricsText(
            text = state.lyricsText,
            isWholeChapter = state.isWholeChapterText,
            isRightToLeft = state.isRightToLeft,
            isTextFailed = state.showsErrorText,
            onComposition = onTextComposition,
            modifier = Modifier.weight(1f),
        )
        ReaderLyricsControls(
            state = state,
            active = active,
            onAction = onAction,
        )
    }
}

/**
 * The verse playing, or the whole chapter for a recording without timings. It takes only text parameters so position
 * ticks skip recomposing it.
 *
 * Scripture follows the Bible version's direction. Playback controls stay in the app's direction, so their icons keep
 * pointing the way the listener's device does.
 */
@Composable
private fun ReaderLyricsText(
    text: String?,
    isWholeChapter: Boolean,
    isRightToLeft: Boolean,
    isTextFailed: Boolean,
    onComposition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SideEffect { onComposition() }
    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (text == null) {
            if (isTextFailed) {
                Text(text = stringResource(UiR.string.generic_request_error_body))
            } else {
                val loadingLabel = stringResource(UiR.string.loading)
                CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = loadingLabel })
            }
            return@Box
        }
        val layoutDirection = if (isRightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr
        val style =
            (if (isWholeChapter) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineSmall)
                .copy(textDirection = if (isRightToLeft) TextDirection.Rtl else TextDirection.Ltr)
        val color = MaterialTheme.readerColorScheme.readerTextPrimaryColor
        val content: @Composable (String) -> Unit = { shown ->
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                Text(
                    text = shown,
                    style = style,
                    color = color,
                    textAlign = if (isWholeChapter) TextAlign.Start else TextAlign.Center,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
        }
        if (rememberIsReducedMotion()) {
            content(text)
        } else {
            AnimatedContent(
                targetState = text,
                transitionSpec = {
                    fadeIn(tween(VERSE_TRANSITION_MILLIS)) togetherWith
                        fadeOut(tween(VERSE_TRANSITION_MILLIS))
                },
                label = "lyricsVerse",
            ) { shown -> content(shown) }
        }
    }
}

@Composable
private fun ReaderLyricsControls(
    state: ReaderLyricsViewModel.State,
    active: ReaderLyricsPhase.Active,
    onAction: (Action) -> Unit,
) {
    if (state.isControlsCollapsed) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            PlayPauseButton(showsPause = state.showsPause, onAction = onAction)
            AudioIconButton(
                icon = Icons.Filled.KeyboardArrowUp,
                label = stringResource(UiR.string.audio_expand_controls),
                onClick = { onAction(Action.ToggleControls) },
            )
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        AudioScrubber(
            progressFraction = state.progressFraction,
            isEnabled = state.isVerseStepEnabled,
            scrubberKey = active.recording,
            onSeek = { onAction(Action.Seek(it)) },
        )
        AudioTransportRow(state = state, active = active, onAction = onAction)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (state.showsNarratorButton) NarratorButton(choices = state.narratorChoices, onAction = onAction)
            if (active.isWholeChapter) SleepTimerButton(choices = state.sleepTimerChoices, onAction = onAction)
            CollapseControlsButton(onAction = onAction)
        }
    }
}
