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
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import com.youversion.platform.ui.views.audio.BibleAudioVerse
import kotlinx.coroutines.flow.StateFlow
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import com.youversion.platform.ui.R as UiR

private const val VERSE_TRANSITION_MILLIS = 300

/** The sleep timer lengths a listener can choose, after Off. */
internal val sleepTimerChoices: List<Duration> =
    listOf(5.minutes, 10.minutes, 15.minutes, 30.minutes, 1.hours, 2.hours)

/** Called each time the Lyrics text composes, so a test can count how often it does. */
internal val LocalLyricsTextCompositionObserver = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * The reader's Lyrics overlay: the verse playing, large, over the controls for the chapter's audio.
 *
 * It shows only while [viewModel]'s session is open. Back closes it and stops its audio, after first dismissing any
 * open sheet or menu. Leaving the screen, or the app stopping other than for a configuration change, ends the session.
 */
@Composable
internal fun ReaderLyrics(
    viewModel: ReaderLyricsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active = state.phase as? ReaderLyricsPhase.Active ?: return
    var showsAttribution by rememberSaveable { mutableStateOf(false) }
    val onAction = viewModel::onAction

    BackHandler { onAction(Action.Back) }
    ReleaseOnLeave { onAction(Action.Release) }

    CompositionLocalProvider(
        LocalLayoutDirection provides
            if (state.isRightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalTextStyle provides
            LocalTextStyle.current.copy(
                textDirection = if (state.isRightToLeft) TextDirection.Rtl else TextDirection.Ltr,
            ),
    ) {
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
                if (active.recording != null) {
                    LyricsIconButton(
                        icon = Icons.Outlined.Info,
                        label = stringResource(UiR.string.bible_version_details_content_desc),
                        onClick = { showsAttribution = true },
                    )
                }
            }
            ReaderLyricsText(
                text = state.lyricsText,
                isWholeChapter = state.displayedVerse == null,
                isRightToLeft = state.isRightToLeft,
                isTextFailed = state.isTextFailed,
                modifier = Modifier.weight(1f),
            )
            ReaderLyricsControls(
                state = state,
                active = active,
                playback = viewModel.playback,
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
                title = { Text(narratorTitle(recording)) },
                text = recording.copyright?.let { copyright -> { Text(copyright) } },
            )
        }
    }
}

/** The verse playing, or the whole chapter for a recording without timings. It reads nothing that ticks. */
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
        val style =
            (if (isWholeChapter) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineSmall)
                .copy(textDirection = if (isRightToLeft) TextDirection.Rtl else TextDirection.Ltr)
        val color = MaterialTheme.readerColorScheme.readerTextPrimaryColor
        val content: @Composable (String) -> Unit = { shown ->
            Text(
                text = shown,
                style = style,
                color = color,
                textAlign = if (isWholeChapter) TextAlign.Start else TextAlign.Center,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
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

/** The only Lyrics composable that reads [playback], so a position tick recomposes nothing else. */
@Composable
private fun ReaderLyricsControls(
    state: ReaderLyricsViewModel.State,
    active: ReaderLyricsPhase.Active,
    playback: StateFlow<ReaderLyricsViewModel.Playback>,
    onAction: (Action) -> Unit,
) {
    val current by playback.collectAsStateWithLifecycle()
    val isReady = active.media is Media.Ready
    if (active.controls == Controls.Collapsed) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            PlayPauseButton(current.showsPause, isEnabled = true, onAction)
            LyricsIconButton(
                icon = Icons.Filled.KeyboardArrowUp,
                label = stringResource(UiR.string.audio_expand_controls),
                onClick = { onAction(Action.ToggleControls) },
            )
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        LyricsScrubber(active.recording, current.positionMilliseconds) { onAction(Action.Seek(it)) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (active.isWholeChapter) {
                LyricsIconButton(
                    icon = Icons.Filled.SkipPrevious,
                    label = stringResource(UiR.string.previous_chapter_aria_label),
                    isEnabled = active.previousChapter != null,
                    onClick = { onAction(Action.GoToAdjacentChapter(isNext = false)) },
                )
            }
            if (active.showsVerseControls) {
                VerseButton(state.previousVerse, Icons.AutoMirrored.Filled.KeyboardArrowLeft, isReady) {
                    onAction(Action.GoToVerse(isNext = false))
                }
            }
            PlayPauseButton(current.showsPause, isEnabled = true, onAction)
            if (active.showsVerseControls) {
                VerseButton(state.nextVerse, Icons.AutoMirrored.Filled.KeyboardArrowRight, isReady) {
                    onAction(Action.GoToVerse(isNext = true))
                }
            }
            if (active.isWholeChapter) {
                LyricsIconButton(
                    icon = Icons.Filled.SkipNext,
                    label = stringResource(UiR.string.next_chapter_aria_label),
                    isEnabled = active.nextChapter != null,
                    onClick = { onAction(Action.GoToAdjacentChapter(isNext = true)) },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            NarratorButton(active, onAction)
            if (active.isWholeChapter) SleepTimerButton(active.sleep, onAction)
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
    target: BibleAudioVerse?,
    icon: ImageVector,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    val numbers = target?.references?.mapNotNull { it.verseStart }.orEmpty()
    if (numbers.isEmpty()) {
        Spacer(modifier = Modifier.size(48.dp))
        return
    }
    val label =
        if (numbers.size > 1) {
            stringResource(UiR.string.audio_verses_indicator, "${numbers.first()}-${numbers.last()}")
        } else {
            stringResource(UiR.string.audio_verse_indicator, numbers.single().toString())
        }
    LyricsIconButton(icon = icon, label = label, isEnabled = isEnabled, onClick = onClick)
}

/** Seeks only when the listener lets go, inside the recording's span. */
@Composable
private fun LyricsScrubber(
    recording: BibleAudioChapterRecording?,
    positionMilliseconds: Long,
    onSeek: (Long) -> Unit,
) {
    val startMilliseconds = recording?.startMilliseconds ?: 0L
    val spanMilliseconds = ((recording?.endMilliseconds ?: 1L) - startMilliseconds).coerceAtLeast(1L)
    var dragFraction by remember(recording) { mutableStateOf<Float?>(null) }
    val fraction = ((positionMilliseconds - startMilliseconds).toFloat() / spanMilliseconds).coerceIn(0f, 1f)
    val progressLabel = stringResource(UiR.string.audio_progress)
    Slider(
        value = dragFraction ?: fraction,
        onValueChange = { dragFraction = it },
        onValueChangeFinished = {
            dragFraction?.let { onSeek(startMilliseconds + (it * spanMilliseconds).roundToLong()) }
            dragFraction = null
        },
        enabled = recording != null,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = progressLabel },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NarratorButton(
    active: ReaderLyricsPhase.Active,
    onAction: (Action) -> Unit,
) {
    val narrators = active.narrators.known
    val selected = active.recording ?: return
    if (narrators.size < 2) return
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
            narrators.forEach { recording ->
                val isSelected = recording.id == selected.id
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = isSelected, role = Role.RadioButton) {
                                showsNarrators = false
                                onAction(Action.SelectNarrator(recording.id))
                            }.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = narratorTitle(recording), modifier = Modifier.weight(1f))
                    if (isSelected) Icon(Icons.Filled.Check, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun SleepTimerButton(
    sleep: Sleep,
    onAction: (Action) -> Unit,
) {
    var showsMenu by rememberSaveable { mutableStateOf(false) }
    val armedDuration: Duration? = (sleep as? Sleep.Armed)?.duration
    Box {
        LyricsIconButton(
            icon = Icons.Outlined.Bedtime,
            label = stringResource(UiR.string.audio_sleep_timer),
            onClick = { showsMenu = true },
        )
        DropdownMenu(expanded = showsMenu, onDismissRequest = { showsMenu = false }) {
            (listOf(null) + sleepTimerChoices).forEach { duration: Duration? ->
                val isArmed = armedDuration == duration
                DropdownMenuItem(
                    text = {
                        Text(duration?.let { sleepTimerLabel(it) } ?: stringResource(UiR.string.audio_sleep_timer_off))
                    },
                    trailingIcon = { if (isArmed) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = {
                        showsMenu = false
                        onAction(Action.SetSleepTimer(duration))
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
private fun narratorTitle(recording: BibleAudioChapterRecording): String =
    if (recording.isDramatized) {
        stringResource(UiR.string.audio_dramatized_narrator, recording.title)
    } else {
        recording.title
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
