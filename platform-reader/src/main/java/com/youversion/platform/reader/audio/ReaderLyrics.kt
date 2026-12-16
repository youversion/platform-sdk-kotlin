package com.youversion.platform.reader.audio

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.ui.theme.readerColorScheme
import java.text.NumberFormat
import java.util.Locale
import kotlin.time.Duration
import com.youversion.platform.ui.R as UiR

private const val VERSE_TRANSITION_MILLIS = 300

/** Called each time the Lyrics text composes, so a test can count how often it does. */
internal val LocalLyricsTextCompositionObserver = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * The reader's Lyrics overlay: the verse playing, large, over the controls for the chapter's audio.
 *
 * It shows only while [state] has `isLyricsOpen == true`. Back closes it and stops its audio, after first dismissing
 * any open sheet or menu. Leaving the screen, or the app stopping other than for a configuration change, ends the
 * session.
 */
@Composable
internal fun ReaderLyrics(
    state: ReaderLyricsViewModel.State,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.phase as? ReaderLyricsPhase.Active ?: return
    var showsAttribution by rememberSaveable { mutableStateOf(false) }

    BackHandler { onAction(Action.Back) }
    ReleaseOnLeave { onAction(Action.Release) }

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
            LyricsIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                label = stringResource(UiR.string.back),
                onClick = { onAction(Action.Back) },
            )
            if (state.showsAttributionButton) {
                LyricsIconButton(
                    icon = Icons.Outlined.Info,
                    label = stringResource(UiR.string.bible_version_details_content_desc),
                    onClick = { showsAttribution = true },
                )
            }
        }
        ReaderLyricsText(
            text = state.lyricsText,
            isWholeChapter = state.isWholeChapterText,
            isRightToLeft = state.isRightToLeft,
            isTextFailed = state.showsErrorText,
            modifier = Modifier.weight(1f),
        )
        ReaderLyricsControls(
            state = state,
            active = active,
            onAction = onAction,
        )
    }

    val recording = active.recording
    if (showsAttribution && recording != null) {
        AlertDialog(
            onDismissRequest = { showsAttribution = false },
            confirmButton = {
                TextButton(onClick = { showsAttribution = false }) { Text(stringResource(UiR.string.ok)) }
            },
            title = { Text(narratorTitle(recording.title, recording.isDramatized)) },
            text = recording.copyright?.let { copyright -> { Text(copyright) } },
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
    modifier: Modifier,
) {
    val observer = LocalLyricsTextCompositionObserver.current
    SideEffect { observer?.invoke() }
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
            PlayPauseButton(state.showsPause, isEnabled = true, onAction)
            LyricsIconButton(
                icon = Icons.Filled.KeyboardArrowUp,
                label = stringResource(UiR.string.audio_expand_controls),
                onClick = { onAction(Action.ToggleControls) },
            )
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        LyricsScrubber(
            progressFraction = state.progressFraction,
            isEnabled = state.isVerseStepEnabled,
            scrubberKey = active.recording,
            onSeek = { onAction(Action.Seek(it)) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (active.isWholeChapter) {
                LyricsIconButton(
                    icon = Icons.Filled.SkipPrevious,
                    label = stringResource(UiR.string.previous_chapter_aria_label),
                    isEnabled = state.isPreviousChapterEnabled,
                    onClick = { onAction(Action.GoToAdjacentChapter(isNext = false)) },
                )
            }
            if (active.showsVerseControls) {
                VerseButton(
                    ranges = state.previousVerseRanges,
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    isEnabled = state.isVerseStepEnabled,
                    onClick = { onAction(Action.GoToVerse(isNext = false)) },
                )
            }
            PlayPauseButton(state.showsPause, isEnabled = true, onAction)
            if (active.showsVerseControls) {
                VerseButton(
                    ranges = state.nextVerseRanges,
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    isEnabled = state.isVerseStepEnabled,
                    onClick = { onAction(Action.GoToVerse(isNext = true)) },
                )
            }
            if (active.isWholeChapter) {
                LyricsIconButton(
                    icon = Icons.Filled.SkipNext,
                    label = stringResource(UiR.string.next_chapter_aria_label),
                    isEnabled = state.isNextChapterEnabled,
                    onClick = { onAction(Action.GoToAdjacentChapter(isNext = true)) },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            NarratorButton(
                choices = state.narratorChoices,
                showsButton = state.showsNarratorButton,
                onAction = onAction,
            )
            if (active.isWholeChapter) SleepTimerButton(state.sleepTimerChoices, onAction)
            LyricsIconButton(
                icon = Icons.Filled.KeyboardArrowDown,
                label = stringResource(UiR.string.audio_collapse_controls),
                onClick = { onAction(Action.ToggleControls) },
            )
        }
    }
}

@Composable
private fun PlayPauseButton(
    showsPause: Boolean,
    isEnabled: Boolean,
    onAction: (Action) -> Unit,
) {
    LyricsIconButton(
        icon = if (showsPause) Icons.Filled.Pause else Icons.Filled.PlayArrow,
        label = stringResource(if (showsPause) UiR.string.audio_pause else UiR.string.audio_play),
        isEnabled = isEnabled,
        onClick = { onAction(Action.TogglePlayback) },
    )
}

@Composable
private fun VerseButton(
    ranges: List<IntRange>,
    icon: ImageVector,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    if (ranges.isEmpty()) {
        Spacer(modifier = Modifier.size(48.dp))
        return
    }
    val single = ranges.singleOrNull()
    val label =
        if (single != null && single.first == single.last) {
            stringResource(UiR.string.audio_verse_indicator, single.first.toString())
        } else {
            val formatted =
                ranges.joinToString(", ") { range ->
                    if (range.first == range.last) range.first.toString() else "${range.first}-${range.last}"
                }
            stringResource(UiR.string.audio_verses_indicator, formatted)
        }
    LyricsIconButton(icon = icon, label = label, isEnabled = isEnabled, onClick = onClick)
}

/** Seeks only when the listener lets go, sending the released fraction for the ViewModel to resolve. */
@Composable
private fun LyricsScrubber(
    progressFraction: Float,
    isEnabled: Boolean,
    scrubberKey: Any?,
    onSeek: (Float) -> Unit,
) {
    var dragFraction by remember(scrubberKey) { mutableStateOf<Float?>(null) }
    val progressLabel = stringResource(UiR.string.audio_progress)
    Slider(
        value = dragFraction ?: progressFraction,
        onValueChange = { dragFraction = it },
        onValueChangeFinished = {
            dragFraction?.let(onSeek)
            dragFraction = null
        },
        enabled = isEnabled,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = progressLabel },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NarratorButton(
    choices: List<NarratorChoice>,
    showsButton: Boolean,
    onAction: (Action) -> Unit,
) {
    if (!showsButton) return
    var showsNarrators by rememberSaveable { mutableStateOf(false) }
    LyricsIconButton(
        icon = Icons.Outlined.RecordVoiceOver,
        label = stringResource(UiR.string.audio_switch_narrator),
        onClick = { showsNarrators = true },
    )
    if (!showsNarrators) return
    ModalBottomSheet(onDismissRequest = { showsNarrators = false }) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(
                text = stringResource(UiR.string.audio_switch_narrator),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            choices.forEach { choice ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = choice.isSelected, role = Role.RadioButton) {
                                showsNarrators = false
                                onAction(Action.SelectNarrator(choice.id))
                            }.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = narratorTitle(choice.title, choice.isDramatized), modifier = Modifier.weight(1f))
                    if (choice.isSelected) Icon(Icons.Filled.Check, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun SleepTimerButton(
    choices: List<SleepTimerChoice>,
    onAction: (Action) -> Unit,
) {
    var showsMenu by rememberSaveable { mutableStateOf(false) }
    Box {
        LyricsIconButton(
            icon = Icons.Outlined.Bedtime,
            label = stringResource(UiR.string.audio_sleep_timer),
            onClick = { showsMenu = true },
        )
        DropdownMenu(expanded = showsMenu, onDismissRequest = { showsMenu = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            choice.duration?.let { sleepTimerLabel(it) }
                                ?: stringResource(UiR.string.audio_sleep_timer_off),
                        )
                    },
                    trailingIcon = { if (choice.isArmed) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = {
                        showsMenu = false
                        onAction(Action.SetSleepTimer(choice.duration))
                    },
                    modifier =
                        Modifier.semantics {
                            selected = choice.isArmed
                            role = Role.RadioButton
                        },
                )
            }
        }
    }
}

@Composable
private fun LyricsIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    isEnabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = isEnabled) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.readerColorScheme.readerTextPrimaryColor.copy(alpha = if (isEnabled) 1f else 0.38f),
        )
    }
}

@Composable
private fun narratorTitle(
    title: String,
    isDramatized: Boolean,
): String =
    if (isDramatized) {
        stringResource(UiR.string.audio_dramatized_narrator, title)
    } else {
        title
    }

/** A sleep timer length in the composition's locale, as a number of minutes on API 23. */
@Composable
private fun sleepTimerLabel(duration: Duration): String {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    return remember(duration, locale) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val measure =
                if (duration.inWholeMinutes % 60 == 0L) {
                    Measure(duration.inWholeHours, MeasureUnit.HOUR)
                } else {
                    Measure(duration.inWholeMinutes, MeasureUnit.MINUTE)
                }
            MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).format(measure)
        } else {
            NumberFormat.getInstance(locale).format(duration.inWholeMinutes)
        }
    }
}

@Composable
private fun rememberIsReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Calls [release] when the caller leaves the composition and when its screen stops, unless for a configuration change. */
@Composable
private fun ReleaseOnLeave(release: () -> Unit) {
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentRelease by rememberUpdatedState(release)
    DisposableEffect(lifecycleOwner, activity) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) currentRelease()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (activity?.isChangingConfigurations != true) currentRelease()
        }
    }
}
