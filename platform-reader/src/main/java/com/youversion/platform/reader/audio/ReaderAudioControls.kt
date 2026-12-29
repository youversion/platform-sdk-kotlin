package com.youversion.platform.reader.audio

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import java.text.NumberFormat
import java.util.Locale
import kotlin.time.Duration
import com.youversion.platform.ui.R as UiR

/** Previous chapter, previous verse, play or pause, next verse, and next chapter, leaving out steps that do not apply. */
@Composable
internal fun AudioTransportRow(
    state: ReaderLyricsViewModel.State,
    active: ReaderLyricsPhase.Active,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active.isWholeChapter) {
            AudioIconButton(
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
        PlayPauseButton(showsPause = state.showsPause, onAction = onAction)
        if (active.showsVerseControls) {
            VerseButton(
                ranges = state.nextVerseRanges,
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                isEnabled = state.isVerseStepEnabled,
                onClick = { onAction(Action.GoToVerse(isNext = true)) },
            )
        }
        if (active.isWholeChapter) {
            AudioIconButton(
                icon = Icons.Filled.SkipNext,
                label = stringResource(UiR.string.next_chapter_aria_label),
                isEnabled = state.isNextChapterEnabled,
                onClick = { onAction(Action.GoToAdjacentChapter(isNext = true)) },
            )
        }
    }
}

/** Plays or pauses. While the chapter loads it sets what happens when the chapter is ready. */
@Composable
internal fun PlayPauseButton(
    showsPause: Boolean,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    AudioIconButton(
        icon = if (showsPause) Icons.Filled.Pause else Icons.Filled.PlayArrow,
        label = stringResource(if (showsPause) UiR.string.audio_pause else UiR.string.audio_play),
        onClick = { onAction(Action.TogglePlayback) },
        modifier = modifier,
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
    AudioIconButton(icon = icon, label = label, isEnabled = isEnabled, onClick = onClick)
}

/**
 * How far playback is, and a way to move it. It seeks only when the listener lets go, sending the released fraction for
 * the ViewModel to resolve.
 *
 * @param scrubberKey What is playing. A drag in progress is dropped when it changes.
 */
@Composable
internal fun AudioScrubber(
    progressFraction: Float,
    isEnabled: Boolean,
    scrubberKey: Any?,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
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
        modifier = modifier.fillMaxWidth().semantics { contentDescription = progressLabel },
    )
}

/** Opens a sheet of the narrators to switch between. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NarratorButton(
    choices: List<NarratorChoice>,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showsNarrators by rememberSaveable { mutableStateOf(false) }
    AudioIconButton(
        icon = Icons.Outlined.RecordVoiceOver,
        label = stringResource(UiR.string.audio_switch_narrator),
        onClick = { showsNarrators = true },
        modifier = modifier,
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

/** Opens a menu of sleep timer lengths, with the one that is set marked. */
@Composable
internal fun SleepTimerButton(
    choices: List<SleepTimerChoice>,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showsMenu by rememberSaveable { mutableStateOf(false) }
    Box(modifier = modifier) {
        AudioIconButton(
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

/** Collapses the Lyrics controls or the audio drawer, and leaves playback as it is. */
@Composable
internal fun CollapseControlsButton(
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    AudioIconButton(
        icon = Icons.Filled.KeyboardArrowDown,
        label = stringResource(UiR.string.audio_collapse_controls),
        onClick = { onAction(Action.ToggleControls) },
        modifier = modifier,
    )
}

/** Shows [recording]'s full title and copyright in a dialog. */
@Composable
internal fun AttributionButton(
    recording: BibleAudioChapterRecording,
    modifier: Modifier = Modifier,
) {
    var showsAttribution by rememberSaveable { mutableStateOf(false) }
    AudioIconButton(
        icon = Icons.Outlined.Info,
        label = stringResource(UiR.string.bible_version_details_content_desc),
        onClick = { showsAttribution = true },
        modifier = modifier,
    )
    if (!showsAttribution) return
    AlertDialog(
        onDismissRequest = { showsAttribution = false },
        confirmButton = {
            TextButton(onClick = { showsAttribution = false }) { Text(stringResource(UiR.string.ok)) }
        },
        title = { Text(narratorTitle(recording.title, recording.isDramatized)) },
        text = recording.copyright?.let { copyright -> { Text(copyright) } },
    )
}

/** An audio control drawn as [icon] and announced as [label]. */
@Composable
internal fun AudioIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = isEnabled, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.readerColorScheme.readerTextPrimaryColor.copy(alpha = if (isEnabled) 1f else 0.38f),
        )
    }
}

@Composable
@ReadOnlyComposable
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

/** Calls [release] when the caller leaves the composition and when its screen stops, unless for a configuration change. */
@Composable
internal fun ReleaseOnLeave(release: () -> Unit) {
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
