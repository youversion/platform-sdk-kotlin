package com.youversion.platform.ui.views.card

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.ui.views.audio.BibleAudioClip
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

internal class BibleCardViewModel(
    reference: BibleReference,
    bibleVersion: BibleVersion?,
    private val bibleVersionRepository: BibleVersionRepository,
    private val audioBiblesApi: AudioBiblesApi,
) : ViewModel() {
    private val _state = MutableStateFlow(State(reference = reference, bibleVersion = bibleVersion))
    val state: StateFlow<State> = _state.asStateFlow()

    private val _events = Channel<Event>()
    val events: Flow<Event> = _events.receiveAsFlow()

    private var hostReference = reference
    private var hostBibleVersion = bibleVersion
    private var isAudioEnabled = false
    private var audioBibleSelection: AudioBibleSelection? = null
    private var versionJob: Job? = null
    private var audioLookupJob: Job? = null

    // ViewModel Behavior
    init {
        loadMissingBibleVersion()
    }

    fun onAction(action: Action) {
        when (action) {
            is Action.OnViewCopyright -> _state.update { it.copy(isShowingCopyright = true) }
            is Action.OnCloseCopyright -> _state.update { it.copy(isShowingCopyright = false) }
            is Action.SwitchToVersion -> switchToVersion(action.versionId)
            is Action.SyncInputs -> syncInputs(action.reference, action.bibleVersion)
            is Action.SyncAudioConfiguration -> syncAudioConfiguration(action.isEnabled, action.audioBibleSelection)
        }
    }

    private fun loadMissingBibleVersion() {
        val versionId = _state.value.reference.versionId
        if (_state.value.bibleVersion != null) return
        versionJob =
            viewModelScope.launch {
                try {
                    val loadedVersion = bibleVersionRepository.version(id = versionId)
                    _state.update { it.copy(bibleVersion = loadedVersion) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _events.send(Event.OnErrorLoadingBibleVersion)
                    Log.e("BibleCard", "Error loading Bible version", e)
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
                    _state.update {
                        it.copy(
                            reference = it.reference.withVersionId(versionId),
                            bibleVersion = newVersion,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _events.send(Event.OnErrorLoadingBibleVersion)
                    Log.e("BibleCard", "Error loading Bible version", e)
                }
                startAudioLookup()
            }
    }

    private fun syncInputs(
        reference: BibleReference,
        bibleVersion: BibleVersion?,
    ) {
        if (reference == hostReference && bibleVersion == hostBibleVersion) return
        hostReference = reference
        hostBibleVersion = bibleVersion
        versionJob?.cancel()
        _state.update {
            it.copy(
                reference = reference,
                bibleVersion = bibleVersion ?: it.bibleVersion?.takeIf { version -> version.id == reference.versionId },
            )
        }
        loadMissingBibleVersion()
        startAudioLookup()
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

    private fun cancelAudioLookup() {
        audioLookupJob?.cancel()
        audioLookupJob = null
        _state.update { it.copy(availableAudioClip = null) }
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
                        Log.w("BibleCard", "Error finding Bible audio", e)
                        null
                    }
                val current = _state.value
                if (current.reference == targetReference && isAudioEnabled && !current.isReferenceUnavailable) {
                    _state.update { it.copy(availableAudioClip = clip) }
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
     */
    data class State(
        val reference: BibleReference,
        val bibleVersion: BibleVersion?,
        val isShowingCopyright: Boolean = false,
        val availableAudioClip: BibleAudioClip? = null,
    ) {
        val isReferenceUnavailable: Boolean
            get() = bibleVersion?.let { !reference.existsIn(it) } ?: false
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

        /** Look up the passage's audio with [audioBibleSelection] when [isEnabled], and otherwise show none. */
        data class SyncAudioConfiguration(
            val isEnabled: Boolean,
            val audioBibleSelection: AudioBibleSelection?,
        ) : Action
    }
}
