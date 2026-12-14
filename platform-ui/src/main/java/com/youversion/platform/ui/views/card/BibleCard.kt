package com.youversion.platform.ui.views.card

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.BibleDefaults
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.ui.R
import com.youversion.platform.ui.di.PlatformUIKoinModule
import com.youversion.platform.ui.icons.YvBibleAppDarkIcon
import com.youversion.platform.ui.icons.YvBibleAppLightIcon
import com.youversion.platform.ui.utilities.ObserveAsEvents
import com.youversion.platform.ui.views.BibleText
import com.youversion.platform.ui.views.BibleTextOptions
import com.youversion.platform.ui.views.versions.BibleVersionPickingButton
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.module.rememberKoinModules
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.parameter.parametersOf
import java.util.UUID

/**
 * Shows a passage with its reference, its version's copyright, and the YouVersion logo.
 *
 * @param reference The passage to show.
 * @param modifier The card's modifier.
 * @param version The passage's version, or `null` to load it.
 * @param fontSize The passage's text size.
 * @param showVersionPicker Whether the card shows a button that switches the passage's version.
 * @param onVersionChange Called with the version the reader picks, when [showVersionPicker] is on.
 * @param audioOptions Turns on a button that plays the passage's audio, when a recording times every verse of it.
 *     `null` hides the button.
 * @param audioBibleSelection Chooses and orders the recordings the card may play. `null` tries them in the server's
 *     order. It is applied each time the card looks up audio, as when its passage or version changes.
 */
@Composable
public fun BibleCard(
    reference: BibleReference,
    modifier: Modifier = Modifier,
    version: BibleVersion? = null,
    fontSize: TextUnit = 23.sp,
    showVersionPicker: Boolean = false,
    onVersionChange: ((BibleVersion) -> Unit)? = null,
    audioOptions: BibleCardAudioOptions? = null,
    audioBibleSelection: AudioBibleSelection? = null,
) {
    BibleCard(
        reference = reference,
        version = version,
        modifier = modifier,
        textOptions =
            BibleTextOptions(
                fontSize = fontSize,
                textColor = MaterialTheme.colorScheme.onBackground,
            ),
        showVersionPicker = showVersionPicker,
        onVersionChange = onVersionChange,
        audioOptions = audioOptions,
        audioBibleSelection = audioBibleSelection,
    )
}

/** Shows a passage. Kept for apps built against the overload without audio. */
@Deprecated("Use the overload that takes audioOptions and audioBibleSelection.", level = DeprecationLevel.HIDDEN)
@Composable
public fun BibleCard(
    reference: BibleReference,
    modifier: Modifier = Modifier,
    version: BibleVersion? = null,
    fontSize: TextUnit = 23.sp,
    showVersionPicker: Boolean = false,
    onVersionChange: ((BibleVersion) -> Unit)? = null,
) {
    BibleCard(
        reference = reference,
        modifier = modifier,
        version = version,
        fontSize = fontSize,
        showVersionPicker = showVersionPicker,
        onVersionChange = onVersionChange,
        audioOptions = null,
    )
}

/** Shows a passage with [textOptions]. Kept for apps built against the overload without audio. */
@Deprecated("Use the overload that takes audioOptions and audioBibleSelection.", level = DeprecationLevel.HIDDEN)
@Composable
public fun BibleCard(
    reference: BibleReference,
    textOptions: BibleTextOptions,
    modifier: Modifier = Modifier,
    version: BibleVersion? = null,
    showVersionPicker: Boolean = false,
    onVersionChange: ((BibleVersion) -> Unit)? = null,
) {
    BibleCard(
        reference = reference,
        textOptions = textOptions,
        modifier = modifier,
        version = version,
        showVersionPicker = showVersionPicker,
        onVersionChange = onVersionChange,
        audioOptions = null,
    )
}

/**
 * Shows a passage with its reference, its version's copyright, and the YouVersion logo, styled by [textOptions].
 *
 * With [audioOptions], a Play button appears beside the reference once a recording of the passage's version has
 * audio and verse timings for the whole passage. One card plays at a time: playing another card stops this one. The
 * card stops its audio when its passage changes, when it leaves the composition, and when its screen stops. Inside
 * [BibleCardAudioPlaybackScope], audio keeps playing while the card scrolls away, until the scope ends. Removing the
 * card's item from a lazy list, as when a keyed passage is replaced, stops the audio.
 *
 * @param reference The passage to show.
 * @param textOptions How the passage's text is drawn.
 * @param modifier The card's modifier.
 * @param version The passage's version, or `null` to load it.
 * @param showVersionPicker Whether the card shows a button that switches the passage's version.
 * @param onVersionChange Called with the version the reader picks, when [showVersionPicker] is on.
 * @param audioOptions Turns on a button that plays the passage's audio, when a recording times every verse of it.
 *     `null` hides the button.
 * @param audioBibleSelection Chooses and orders the recordings the card may play. `null` tries them in the server's
 *     order. It is applied each time the card looks up audio, as when its passage or version changes.
 */
@OptIn(ExperimentalMaterial3Api::class, KoinExperimentalAPI::class)
@Composable
public fun BibleCard(
    reference: BibleReference,
    textOptions: BibleTextOptions,
    modifier: Modifier = Modifier,
    version: BibleVersion? = null,
    showVersionPicker: Boolean = false,
    onVersionChange: ((BibleVersion) -> Unit)? = null,
    audioOptions: BibleCardAudioOptions? = null,
    audioBibleSelection: AudioBibleSelection? = null,
) {
    KoinIsolatedContext(
        context = PlatformKoinGraph.koinApplication,
    ) {
        rememberKoinModules { listOf(PlatformUIKoinModule) }

        val context = LocalContext.current
        val versionLoadError by rememberUpdatedState(stringResource(R.string.bible_version_load_error))

        val viewModelKey = rememberSaveable { UUID.randomUUID().toString() }
        val viewModel: BibleCardViewModel =
            koinViewModel(key = viewModelKey) { parametersOf(reference, version) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        ObserveAsEvents(viewModel.events) { event ->
            when (event) {
                is BibleCardViewModel.Event.OnErrorLoadingBibleVersion -> {
                    Toast
                        .makeText(
                            context,
                            versionLoadError,
                            Toast.LENGTH_LONG,
                        ).show()
                }
            }
        }

        LaunchedEffect(viewModel, reference, version) {
            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(reference, version))
        }

        val cardId = rememberSaveable { UUID.randomUUID().toString() }
        val scopeId = LocalBibleCardAudioScopeId.current
        val playbackController = rememberBibleAudioPlaybackController()
        val playbackState by playbackController.state.collectAsStateWithLifecycle()
        val audioClip = state.availableAudioClip.takeIf { audioOptions != null && !state.isReferenceUnavailable }
        val latestAudioOptions = rememberLatestNonNull(audioOptions)
        val latestAudioBibleSelection by rememberUpdatedState(audioBibleSelection)
        val hasAudioBibleSelection = audioBibleSelection != null
        val lastReference = remember { mutableStateOf(state.reference) }

        LaunchedEffect(viewModel, audioOptions != null, hasAudioBibleSelection) {
            viewModel.onAction(
                BibleCardViewModel.Action.SyncAudioConfiguration(
                    isEnabled = audioOptions != null,
                    audioBibleSelection =
                        if (hasAudioBibleSelection) {
                            {
                                passage,
                                audioBibles,
                                ->
                                latestAudioBibleSelection?.invoke(passage, audioBibles).orEmpty()
                            }
                        } else {
                            null
                        },
                ),
            )
        }
        LaunchedEffect(state.reference) {
            if (lastReference.value != state.reference) {
                lastReference.value = state.reference
                playbackController.stop(ownerId = cardId)
            }
        }
        LaunchedEffect(audioClip == null) {
            if (audioClip == null) playbackController.stop(ownerId = cardId)
        }
        if (playbackState.activeOwnerId == cardId) {
            SideEffect {
                playbackController.replaceCallbacks(
                    ownerId = cardId,
                    onStarted = { latestAudioOptions.value?.onPlaybackStarted?.invoke() },
                    onStopped = { latestAudioOptions.value?.onPlaybackStopped?.invoke() },
                )
            }
        }
        val pinnableContainer = LocalPinnableContainer.current
        if (scopeId != null && pinnableContainer != null && playbackState.activeOwnerId == cardId) {
            DisposableEffect(pinnableContainer) {
                val pinnedHandle = pinnableContainer.pin()
                onDispose { pinnedHandle.release() }
            }
        }
        if (scopeId == null || pinnableContainer != null) {
            StopBibleAudioOnLeave { playbackController.stop(ownerId = cardId) }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = modifier,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                HeaderReference(
                    reference = state.reference,
                    version = state.bibleVersion,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    var pickerPillHeight by remember { mutableStateOf(ButtonDefaults.MinHeight) }
                    if (audioOptions != null && audioClip != null) {
                        val isActiveCard = playbackState.activeOwnerId == cardId
                        val showsPause = isActiveCard && playbackState.isPlaybackRequested
                        BibleCardAudioButton(
                            showsPause = showsPause,
                            progress = playbackState.progress.takeIf { showsPause },
                            audioOptions = audioOptions,
                            diameter = if (showVersionPicker) pickerPillHeight else ButtonDefaults.MinHeight,
                            onClick = {
                                playbackController.toggle(
                                    clip = audioClip,
                                    ownerId = cardId,
                                    scopeId = scopeId ?: cardId,
                                    onStarted = { latestAudioOptions.value?.onPlaybackStarted?.invoke() },
                                    onStopped = { latestAudioOptions.value?.onPlaybackStopped?.invoke() },
                                )
                            },
                        )
                    }
                    if (showVersionPicker) {
                        BibleVersionPickingButton(
                            initialVersionId = state.reference.versionId,
                            modifier = Modifier.testTag("bible_card_version_picker"),
                            onVersionChange = { newVersion ->
                                viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(newVersion.id))
                                onVersionChange?.invoke(newVersion)
                            },
                            onPillHeightChange = { pickerPillHeight = it },
                        )
                    }
                }
            }
            if (state.isReferenceUnavailable) {
                UnavailableReferenceView()
            } else {
                BibleText(
                    reference = state.reference,
                    textOptions = textOptions,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Copyright(
                    version = state.bibleVersion,
                    onClick = { viewModel.onAction(BibleCardViewModel.Action.OnViewCopyright) },
                )
                Image(
                    imageVector =
                        if (isSystemInDarkTheme()) YvBibleAppDarkIcon else YvBibleAppLightIcon,
                    contentDescription = "YouVersion Logo",
                )
            }
        }

        if (state.isShowingCopyright) {
            ModalBottomSheet(
                onDismissRequest = { viewModel.onAction(BibleCardViewModel.Action.OnCloseCopyright) },
            ) {
                CopyrightSheetContent(
                    version = state.bibleVersion,
                )
            }
        }
    }
}

/**
 * Remembers [value] each time it is not `null`, so a callback can still be reached after the host removes it, as
 * when it turns audio off while the card plays.
 */
@Composable
private fun <T : Any> rememberLatestNonNull(value: T?): State<T?> {
    val latest = remember { mutableStateOf(value) }
    if (value != null) latest.value = value
    return latest
}

@Composable
private fun HeaderReference(
    reference: BibleReference,
    version: BibleVersion?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        version
            ?.displayTitle(reference)
            ?.let { refText ->
                Text(
                    text = refText,
                    style =
                        TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                )
            }
    }
}

@Composable
private fun UnavailableReferenceView() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
        )
        Text(
            text = stringResource(R.string.passage_unavailable),
        )
    }
}

@Composable
private fun RowScope.Copyright(
    version: BibleVersion?,
    onClick: () -> Unit = {},
) {
    val copyright = version?.attribution() ?: ""
    Text(
        text = copyright,
        textAlign = TextAlign.Start,
        maxLines = 4,
        style =
            TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            ),
        modifier =
            Modifier
                .weight(1f)
                .clickable(
                    interactionSource = null,
                    enabled = true,
                    indication = ripple(),
                    onClick = onClick,
                ),
    )
}

@Composable
private fun CopyrightSheetContent(version: BibleVersion?) {
    Column(
        modifier =
            Modifier
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = version?.localizedTitle ?: stringResource(R.string.widget_copyright),
            style =
                TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                ),
            modifier = Modifier.padding(bottom = 16.dp),
        )

        Text(
            text = version?.attribution(shouldPreferPromotionalContent = true) ?: "",
        )
        Spacer(modifier = Modifier.height(40.dp))
    }
}

@Preview
@Composable
private fun Preview_BibleCard() {
    MaterialTheme {
        Surface {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(20.dp),
            ) {
                BibleCard(
                    reference =
                        BibleReference(
                            versionId = BibleDefaults.VERSION_ID,
                            bookUSFM = "2CO",
                            chapter = 1,
                            verseStart = 3,
                            verseEnd = 5,
                        ),
                    version = BibleVersion.preview,
                    fontSize = 18.sp,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.Center),
                )
            }
        }
    }
}
