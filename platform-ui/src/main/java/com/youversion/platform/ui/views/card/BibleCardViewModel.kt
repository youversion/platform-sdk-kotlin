package com.youversion.platform.ui.views.card

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.ui.views.audio.BibleAudioClip
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackController
import com.youversion.platform.ui.views.audio.BibleAudioSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

internal class BibleCardViewModel(
    reference: BibleReference,
    bibleVersion: BibleVersion?,
    private val bibleVersionRepository: BibleVersionRepository,
    private val audioBiblesApi: AudioBiblesApi,
    private val playbackController: BibleAudioPlaybackController,
) : ViewModel() {
    private val ownerId = UUID.randomUUID().toString()
    private val _state =
        MutableStateFlow(State(ownerId = ownerId, reference = reference, bibleVersion = bibleVersion))
    val state: StateFlow<State> = _state.asStateFlow()

    private val _events = Channel<Event>()
    val events: Flow<Event> = _events.receiveAsFlow()

    private var hostReference = reference
    private var hostBibleVersion = bibleVersion
    private var isAudioEnabled = false
    private var audioBibleSelection: AudioBibleSelection? = null
    private var onPlaybackStarted: (() -> Unit)? = null
    private var onPlaybackStopped: (() -> Unit)? = null
    private var versionJob: Job? = null
    private var audioLookupJob: Job? = null

    // ViewModel Behavior
    init {
        loadMissingBibleVersion()
        viewModelScope.launch {
            playbackController.state.collect { playback ->
                _state.update { current ->
                    val isThisOwner = playback.activeOwnerId == current.ownerId
                    val nextOwnerId = playback.activeOwnerId.takeIf { isThisOwner }
                    val isPlaybackRequestedForOwner = playback.isPlaybackRequested && isThisOwner
                    val nextProgress = playback.progress.takeIf { isThisOwner }
                    if (
                        current.playbackOwnerId == nextOwnerId &&
                        current.isPlaybackRequested == isPlaybackRequestedForOwner &&
                        current.playbackProgress == nextProgress
                    ) {
                        current
                    } else {
                        current.copy(
                            playbackOwnerId = nextOwnerId,
                            isPlaybackRequested = isPlaybackRequestedForOwner,
                            playbackProgress = nextProgress,
                        )
                    }
                }
            }
        }
    }

    fun onAction(action: Action) {
        when (action) {
            is Action.OnViewCopyright -> {
                _state.update { it.copy(isShowingCopyright = true) }
            }

            is Action.OnCloseCopyright -> {
                _state.update { it.copy(isShowingCopyright = false) }
            }

            is Action.SwitchToVersion -> {
                switchToVersion(action.versionId)
            }

            is Action.SyncInputs -> {
                syncInputs(action.reference, action.bibleVersion)
            }

            is Action.SyncAudioConfiguration -> {
                syncAudioConfiguration(action.isEnabled, action.audioBibleSelection)
            }

            is Action.ReplacePlaybackCallbacks -> {
                replacePlaybackCallbacks(action.onPlaybackStarted, action.onPlaybackStopped)
            }

            is Action.ToggleAudio -> {
                toggleAudio(action.scopeId)
            }

            is Action.StopAudio -> {
                playbackController.stop(ownerId)
            }
        }
    }

    private fun loadMissingBibleVersion() {
        val versionId = _state.value.reference.versionId
        if (_state.value.bibleVersion != null) return
        versionJob =
            viewModelScope.launch {
                try {
                    val loadedVersion = bibleVersionRepository.version(id = versionId)
                    publish { current ->
                        if (current.reference.versionId != versionId || current.bibleVersion != null) {
                            current
                        } else {
                            val withVersion = current.copy(bibleVersion = loadedVersion)
                            if (withVersion.isReferenceUnavailable) {
                                withVersion.copy(availableAudioClip = null)
                            } else {
                                withVersion
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _events.send(Event.OnErrorLoadingBibleVersion)
                    Logger.e("Error loading Bible version", e)
                }
            }
    }

    private fun switchToVersion(versionId: Int) {
        if (versionId == _state.value.reference.versionId) {
            versionJob?.cancel()
            versionJob = null
            if (_state.value.bibleVersion == null) loadMissingBibleVersion()
            if (isAudioEnabled && _state.value.availableAudioClip == null) startAudioLookup()
            return
        }
        versionJob?.cancel()
        cancelAudioLookup()
        versionJob =
            viewModelScope.launch {
                try {
                    val newVersion = bibleVersionRepository.version(id = versionId)
                    publish {
                        it.copy(
                            reference = it.reference.withVersionId(versionId),
                            bibleVersion = newVersion,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _events.send(Event.OnErrorLoadingBibleVersion)
                    Logger.e("Error loading Bible version", e)
                }
                startAudioLookup()
            }
    }

    private fun syncInputs(
        reference: BibleReference,
        bibleVersion: BibleVersion?,
    ) {
        if (reference == hostReference && hostBibleVersion.rendersLike(bibleVersion, reference)) return
        val hasReferenceChanged = reference != _state.value.reference
        val isShownPassageUnavailable = _state.value.isReferenceUnavailable
        hostReference = reference
        hostBibleVersion = bibleVersion
        versionJob?.cancel()
        publish { current ->
            val nextVersion =
                bibleVersion ?: current.bibleVersion?.takeIf { version -> version.id == reference.versionId }
            val withInputs = current.copy(reference = reference, bibleVersion = nextVersion)
            if (hasReferenceChanged || withInputs.isReferenceUnavailable) {
                withInputs.copy(availableAudioClip = null)
            } else {
                withInputs
            }
        }
        loadMissingBibleVersion()
        val isPassageAvailable = !_state.value.isReferenceUnavailable
        val isClipMissing = isAudioEnabled && isPassageAvailable && _state.value.availableAudioClip == null
        if (hasReferenceChanged || (isShownPassageUnavailable && isPassageAvailable) || isClipMissing) {
            startAudioLookup()
        }
    }

    private fun syncAudioConfiguration(
        isEnabled: Boolean,
        selection: AudioBibleSelection?,
    ) {
        val isSameConfiguration = isAudioEnabled == isEnabled && (audioBibleSelection != null) == (selection != null)
        isAudioEnabled = isEnabled
        audioBibleSelection = selection
        if (isSameConfiguration && (!isEnabled || _state.value.availableAudioClip != null)) return
        startAudioLookup()
    }

    private fun replacePlaybackCallbacks(
        onStarted: (() -> Unit)?,
        onStopped: (() -> Unit)?,
    ) {
        onPlaybackStarted = onStarted
        onPlaybackStopped = onStopped
    }

    private fun cancelAudioLookup() {
        audioLookupJob?.cancel()
        audioLookupJob = null
        publish { it.copy(availableAudioClip = null) }
    }

    private fun toggleAudio(scopeId: String) {
        val clip = _state.value.availableAudioClip ?: return
        playbackController.toggle(
            clip = clip,
            ownerId = ownerId,
            scopeId = scopeId,
            onStarted = { onPlaybackStarted?.invoke() },
            onStopped = { onPlaybackStopped?.invoke() },
        )
    }

    private fun publish(transform: (State) -> State) {
        val previous = _state.value
        val transformed = transform(previous)
        val hasVersionContentChanged =
            !previous.bibleVersion.rendersLike(transformed.bibleVersion, transformed.reference)
        val next =
            if (hasVersionContentChanged) {
                transformed.copy(versionGeneration = previous.versionGeneration + 1)
            } else {
                transformed
            }
        _state.value = next
        val hasPassageChanged = previous.reference != next.reference
        val isClipCleared = previous.availableAudioClip != null && next.availableAudioClip == null
        if (hasPassageChanged || isClipCleared) playbackController.stop(ownerId)
    }

    private fun BibleVersion?.rendersLike(
        other: BibleVersion?,
        reference: BibleReference,
    ): Boolean {
        if (this == null || other == null) return this == null && other == null
        return displayTitle(reference) == other.displayTitle(reference) &&
            copyright == other.copyright &&
            promotionalContent == other.promotionalContent &&
            title == other.title &&
            localizedTitle == other.localizedTitle &&
            books == other.books
    }

    private fun startAudioLookup() {
        cancelAudioLookup()
        val targetReference = _state.value.reference
        if (!isAudioEnabled || _state.value.isReferenceUnavailable) return
        val selection = audioBibleSelection
        audioLookupJob =
            viewModelScope.launch {
                val clip =
                    try {
                        BibleAudioSource.clip(targetReference, audioBiblesApi, selection)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.w("Error finding Bible audio", e)
                        null
                    }
                _state.update { current ->
                    if (current.reference == targetReference && isAudioEnabled && !current.isReferenceUnavailable) {
                        current.copy(availableAudioClip = clip)
                    } else {
                        current
                    }
                }
            }
    }

    // ----- State

    /**
     * What the card shows.
     *
     * @property reference The passage shown, in the version shown.
     * @property bibleVersion The version shown, or `null` while it loads.
     * @property isShowingCopyright Whether the copyright sheet is open.
     * @property availableAudioClip The passage's audio, or `null` while it is looked up, when audio is off, or when no
     *     recording plays the passage.
     * @property ownerId This card's playback owner.
     * @property playbackOwnerId The owner whose clip is loaded, or `null` when nothing is.
     * @property isPlaybackRequested Whether that owner asked to hear audio that has not paused or ended.
     * @property playbackProgress How far through that clip playback is, from `0` to `1`, or `null` before it starts.
     * @property versionGeneration Changes when a replacement version has the same id but different text, copyright, or
     *     books. [BibleVersion.equals] compares only the id, so [StateFlow] would otherwise keep the previous version.
     */
    data class State(
        val ownerId: String,
        val reference: BibleReference,
        val bibleVersion: BibleVersion?,
        val isShowingCopyright: Boolean = false,
        val availableAudioClip: BibleAudioClip? = null,
        val playbackOwnerId: String? = null,
        val isPlaybackRequested: Boolean = false,
        val playbackProgress: Float? = null,
        val versionGeneration: Int = 0,
    ) {
        val isReferenceUnavailable: Boolean
            get() = bibleVersion?.let { !reference.existsIn(it) } ?: false

        /** The reference line, such as "John 1:1 NIV", or `null` while the version loads. */
        val headerTitle: String?
            get() = bibleVersion?.displayTitle(reference)

        /** Whether the play button is shown. The clip is present only when audio is on and the passage can play. */
        val showsAudioButton: Boolean
            get() = availableAudioClip != null

        /** Whether this card's button shows Pause. */
        val showsPause: Boolean
            get() = playbackOwnerId == ownerId && isPlaybackRequested

        /** This card's progress ring, or `null` while its button shows Play. */
        val audioProgress: Float?
            get() = playbackProgress.takeIf { showsPause }

        /** Whether this card owns the clip that is loaded, including while it is paused. */
        val isActiveAudioOwner: Boolean
            get() = playbackOwnerId == ownerId
    }

    // ----- Events
    sealed interface Event {
        data object OnErrorLoadingBibleVersion : Event
    }

    // ----- Actions
    sealed interface Action {
        data object OnViewCopyright : Action

        data object OnCloseCopyright : Action

        /** Show the passage in the version with [versionId], once that version has loaded. */
        data class SwitchToVersion(
            val versionId: Int,
        ) : Action

        /** The host passed [reference] and [bibleVersion]; show them when they differ from what it passed before. */
        data class SyncInputs(
            val reference: BibleReference,
            val bibleVersion: BibleVersion?,
        ) : Action

        /**
         * Stores [onPlaybackStarted] and [onPlaybackStopped], including `null`, for the next start or stop.
         * Does not look up audio again.
         */
        data class ReplacePlaybackCallbacks(
            val onPlaybackStarted: (() -> Unit)?,
            val onPlaybackStopped: (() -> Unit)?,
        ) : Action

        /** Look up the passage's audio with [audioBibleSelection] when [isEnabled], and otherwise show none. */
        data class SyncAudioConfiguration(
            val isEnabled: Boolean,
            val audioBibleSelection: AudioBibleSelection?,
        ) : Action

        /** Play, pause, or resume this card's clip. [scopeId] is the screen scope, or this card when it has none. */
        data class ToggleAudio(
            val scopeId: String,
        ) : Action

        /** Stop this card's clip. Another card's clip keeps playing. */
        data object StopAudio : Action
    }
}
