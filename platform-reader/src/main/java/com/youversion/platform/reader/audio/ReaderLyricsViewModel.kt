package com.youversion.platform.reader.audio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.UserSettingsRepository
import com.youversion.platform.ui.views.audio.BibleAudioChapterLoader
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackPhase
import com.youversion.platform.ui.views.audio.BibleAudioTransport
import com.youversion.platform.ui.views.audio.BibleAudioVerse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToLong
import kotlin.time.Duration

/**
 * Runs the reader's audio session: whether the reader's chapter has audio, and, while Lyrics or the audio drawer is
 * open, what plays.
 *
 * The reader's own reference arrives through [passageHost], the only place a recording load starts. A chapter step
 * does not load audio itself: it asks [passageHost] to show the chapter, and the load starts once the reader reports
 * that chapter. Every load takes a new generation, and a result applies only to the generation that is still current.
 * Audio starts only while the generation, the play intent, the sleep deadline, and ownership of [transport] all still
 * allow it. A pause withdraws permission to open the next chapter, including a pause from outside the session, such as
 * headphones unplugged or audio focus lost. Another owner starting audio withdraws the play intent too, even when its
 * audio stops before the session's chapter is ready.
 *
 * A navigation the reader has pending comes before moving on by itself. A chapter that ends meanwhile waits with its
 * play intent kept, so another passage the reader settles on plays. When the reader stays where it was because a version
 * failed to load, the next chapter plays. When it stays because it was asked for the passage it already showed, such as
 * by a search result in the same chapter, the session stays there too, silent.
 *
 * Only a narrator the user selects is saved to [userSettingsRepository], by its stable id. Every load prefers the
 * saved narrator when the host's selection allows it, and a fallback to another recording leaves it saved. A selected
 * narrator with no stable id is not saved, but in its Bible version it is preferred over the saved one until another
 * narrator plays or it cannot play, in which case the saved narrator is tried before other catalog entries.
 *
 * Lyrics and the drawer share all of this. They differ in what Open does while a session is open, in what Back does,
 * and in that only Lyrics loads the chapter's text, because with the drawer the reader still shows it.
 *
 * @param verseTexts The plain text of each verse in a chapter, keyed by verse number.
 * @param elapsedRealtime The clock the sleep deadline is measured on.
 * @param audioMode Whether Play opens Lyrics or the audio drawer.
 */
internal class ReaderLyricsViewModel(
    private val transport: BibleAudioTransport,
    private val loader: BibleAudioChapterLoader,
    private var selection: AudioBibleSelection?,
    private val passageHost: ReaderPassageHost,
    private val bibleReaderRepository: BibleReaderRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val verseTexts: suspend (BibleReference) -> Map<Int, String>?,
    private val elapsedRealtime: () -> Long,
    private var audioMode: BibleReaderAudioMode = BibleReaderAudioMode.Lyrics,
) : ViewModel() {
    private val ownerId = UUID.randomUUID().toString()
    private val scopeId = UUID.randomUUID().toString()
    private val _state = MutableStateFlow(State())
    private var pendingChapterRequestId: Long? = null
    private var chapterRequestId = 0L
    private var chapterRequestJob: Job? = null
    private var readerPassage = ReaderPassage(null, null)
    private var load: Load? = null
    private var loadJob: Job? = null
    private var loadGeneration = 0L
    private var hasLookupFailed = false
    private var sleepGeneration = 0L
    private var sleepJob: Job? = null
    private var textChapter: BibleReference? = null
    private var textJob: Job? = null
    private var sessionNarrator: SessionNarrator? = null
    private var shouldAdvanceOnCompletion = false

    val state: StateFlow<State> = _state.asStateFlow()

    private val active: ReaderLyricsPhase.Active?
        get() = _state.value.phase as? ReaderLyricsPhase.Active

    private val isOwner: Boolean
        get() = transport.state.value.activeOwnerId == ownerId

    init {
        passageHost.passages
            .distinctUntilChanged { old, new -> old == new && !hasLookupFailed }
            .onEach { passage -> syncReader(passage, chapterRequestId = null) }
            .launchIn(viewModelScope)
        transport.state
            .onEach { transportState ->
                val isCurrentOwner = transportState.activeOwnerId == ownerId
                if (isCurrentOwner && transportState.phase == BibleAudioPlaybackPhase.Paused) {
                    shouldAdvanceOnCompletion = false
                }
                val position = if (isCurrentOwner) transportState.positionMilliseconds else null
                if (position != null) {
                    moveTo(position, transportState)
                } else {
                    _state.update { it.copy(showsPause = showsPauseFor(it.phase, transportState)) }
                }
            }.launchIn(viewModelScope)
        transport.state
            .map { it.activeOwnerId to it.isPlaybackRequested }
            .distinctUntilChanged()
            .onEach { (activeOwnerId, isPlaybackRequested) ->
                if (activeOwnerId != null && activeOwnerId != ownerId && isPlaybackRequested) withdrawPlayIntent()
            }.launchIn(viewModelScope)
    }

    /** Handles [action]. */
    fun onAction(action: Action) {
        when (action) {
            is Action.Open -> open()
            is Action.Back -> goBack()
            is Action.Release -> close()
            is Action.ToggleControls -> toggleControls()
            is Action.TogglePlayback -> togglePlayback()
            is Action.GoToAdjacentChapter -> goToAdjacentChapter(action.isNext)
            is Action.GoToVerse -> goToVerse(action.isNext)
            is Action.Seek -> seekToFraction(action.fraction)
            is Action.SelectNarrator -> selectNarrator(action.id)
            is Action.SetSleepTimer -> setSleepTimer(action.duration)
            is Action.UpdateAudioBibleSelection -> selection = action.selection
            is Action.UpdateAudioMode -> updateAudioMode(action.audioMode)
            is Action.SetReadAlongSuspended -> setReadAlongSuspended(action.isSuspended)
        }
    }

    override fun onCleared() {
        transport.stop(ownerId)
    }

    /**
     * Brings the session in line with [passage]. While a requested chapter has yet to show, a passage the reader is
     * still leaving is ignored, and one it settled on is followed even when it is not that chapter. A sleep timer past
     * its deadline expires first, so a play intent it should have ended neither opens a chapter nor carries over. A
     * navigation that landed on the session's own chapter keeps an ended chapter from moving on to the next.
     */
    private fun syncReader(
        passage: ReaderPassage,
        chapterRequestId: Long?,
    ) {
        val hasLandedNavigation = passage.navigationCount != readerPassage.navigationCount
        readerPassage = passage
        expireSleepIfDue()
        val reference = passage.reference
        val active = active
        val pending = pendingChapterRequestId
        if (active != null && pending != null && chapterRequestId != pending && passage.isNavigationPending) return
        pendingChapterRequestId = null
        when {
            active != null && reference == active.reference -> {
                render(active.withAdjacentChapters())
                val media = active.media
                if (media is Media.Loading && load?.generation != media.generation) {
                    startLoad(active.reference, media.generation)
                }
                val hasSettled = hasLandedNavigation || !passage.isNavigationPending
                if (media is Media.Ready && media.isAwaitingNavigation && hasSettled) {
                    withdrawPlayIntent()
                    if (!hasLandedNavigation) playNextChapter()
                }
            }

            active != null &&
                active.presentation == AudioPresentation.Drawer &&
                reference != null -> {
                alignDrawerTo(active, reference)
            }

            active != null -> {
                endSession()
                checkAvailability(reference)
            }

            load == null || load?.reference != reference || hasLookupFailed -> {
                checkAvailability(reference)
            }
        }
    }

    /**
     * Keeps the drawer session on [reference] after the reader moved there, stopping the chapter that was playing and
     * looking up the new one. Play and pause intent, the controls, and the sleep timer stay as they were.
     */
    private fun alignDrawerTo(
        active: ReaderLyricsPhase.Active,
        reference: BibleReference,
    ) {
        val intent = currentIntent(active)
        transport.stop(ownerId)
        loadJob?.cancel()
        load = null
        chapterRequestJob?.cancel()
        chapterRequestJob = null
        pendingChapterRequestId = null
        val generation = ++loadGeneration
        render(
            phase =
                active
                    .copy(
                        reference = reference,
                        media = Media.Loading(generation, intent),
                        narrators = NarratorList.Partial(emptyList()),
                    ).withAdjacentChapters(),
            positionMilliseconds = 0L,
        )
        startLoad(reference, generation)
    }

    private fun checkAvailability(reference: BibleReference?) {
        val generation = ++loadGeneration
        if (reference == null) {
            loadJob?.cancel()
            load = Load(null, generation)
            render(ReaderLyricsPhase.Idle(Availability.Unavailable))
            return
        }
        render(ReaderLyricsPhase.Idle(Availability.Checking(hasPreviousAudio = hasAudio(_state.value.phase))))
        startLoad(reference, generation)
    }

    /**
     * Whether [phase] is on a chapter with audio. While a lookup is pending this is the answer from the last chapter
     * whose lookup finished, so quick chapter changes keep it.
     */
    private fun hasAudio(phase: ReaderLyricsPhase): Boolean =
        when (phase) {
            is ReaderLyricsPhase.Idle -> {
                when (val availability = phase.availability) {
                    is Availability.Playable -> true
                    is Availability.Checking -> availability.hasPreviousAudio
                    is Availability.Unavailable -> false
                }
            }

            is ReaderLyricsPhase.Active -> {
                phase.media !is Media.Failed
            }
        }

    private fun startLoad(
        reference: BibleReference,
        generation: Long,
    ) {
        loadJob?.cancel()
        load = Load(reference, generation)
        hasLookupFailed = false
        val session = sessionNarrator?.takeIf { it.versionId == reference.versionId }
        val preferredId = session?.id
        val preferredStableId = userSettingsRepository.readerAudioBibleStableId
        val isPreferredIdFirst = session is SessionNarrator.ExplicitWithoutStableId
        loadJob =
            viewModelScope.launch {
                try {
                    loader
                        .recordings(
                            reference,
                            selection,
                            preferredId,
                            preferredStableId,
                            isPreferredIdFirst,
                        ).collect { found ->
                            val hasFailure = found.isSettled && found.recordings.isEmpty() && found.hasLookupFailure
                            if (hasFailure) hasLookupFailed = true
                            onRecordings(generation, found.recordings, found.isSettled, hasFailure)
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    hasLookupFailed = true
                    Logger.e("Could not look up Audio Bible recordings", e)
                    onRecordings(generation, emptyList(), isSettled = true, hasFailure = true)
                }
            }
    }

    private fun onRecordings(
        generation: Long,
        found: List<BibleAudioChapterRecording>,
        isSettled: Boolean,
        hasFailure: Boolean,
    ) {
        if (load?.generation != generation) return
        expireSleepIfDue()
        when (val phase = _state.value.phase) {
            is ReaderLyricsPhase.Idle -> {
                val recording = (phase.availability as? Availability.Playable)?.recording ?: found.firstOrNull()
                val availability =
                    if (recording == null) {
                        Availability.Unavailable
                    } else {
                        Availability.Playable(recording, narrators(found, isSettled))
                    }
                render(ReaderLyricsPhase.Idle(availability))
            }

            is ReaderLyricsPhase.Active -> {
                when (val media = phase.media) {
                    is Media.Loading -> {
                        if (media.generation == generation) onChapterFound(phase, media, found, isSettled, hasFailure)
                    }

                    is Media.Ready -> {
                        if (media.generation == generation && found.isNotEmpty()) {
                            render(phase.copy(narrators = narrators(found, isSettled)))
                        }
                    }

                    is Media.Failed -> {}
                }
            }
        }
    }

    private fun onChapterFound(
        active: ReaderLyricsPhase.Active,
        media: Media.Loading,
        found: List<BibleAudioChapterRecording>,
        isSettled: Boolean,
        hasFailure: Boolean,
    ) {
        val recording = found.firstOrNull()
        if (recording == null) {
            if (hasFailure) {
                render(active.copy(media = Media.Failed).withReachableRetry())
            } else {
                endSession()
                render(ReaderLyricsPhase.Idle(Availability.Unavailable))
            }
            return
        }
        val playingOwnerId = transport.state.value.activeOwnerId
        retainSessionNarrator(recording.reference.versionId, recording.id)
        render(
            phase =
                active.copy(
                    media = Media.Ready(media.generation, recording),
                    narrators = narrators(found, isSettled),
                ),
            positionMilliseconds = recording.startMilliseconds,
        )
        if (media.intent == TransportIntent.Playing && (playingOwnerId == null || playingOwnerId == ownerId)) {
            start(recording, recording.startMilliseconds, isSoundRequested = true)
        }
    }

    private fun open() {
        when (val phase = _state.value.phase) {
            is ReaderLyricsPhase.Idle -> {
                openSession(phase.availability)
            }

            is ReaderLyricsPhase.Active -> {
                if (phase.presentation == AudioPresentation.Drawer && phase.media is Media.Ready) toggleControls()
            }
        }
    }

    private fun openSession(availability: Availability) {
        if (availability !is Availability.Playable) return
        val load = load ?: return
        val reference = load.reference ?: return
        val recording = availability.recording
        retainSessionNarrator(reference.versionId, recording.id)
        render(
            phase =
                ReaderLyricsPhase
                    .Active(
                        reference = reference,
                        controls = Controls.Expanded,
                        media = Media.Ready(load.generation, recording),
                        narrators = availability.narrators,
                        sleep = Sleep.Off,
                        nextChapter = null,
                        previousChapter = null,
                        presentation = audioMode.presentation,
                    ).withAdjacentChapters(),
            positionMilliseconds = recording.startMilliseconds,
        )
        if (audioMode.presentation == AudioPresentation.Lyrics) loadText(reference)
        start(recording, recording.startMilliseconds, isSoundRequested = true)
    }

    private fun updateAudioMode(audioMode: BibleReaderAudioMode) {
        this.audioMode = audioMode
        val active = active ?: return
        if (active.presentation == audioMode.presentation) return
        render(active.copy(presentation = audioMode.presentation).withReachableRetry())
        if (audioMode.presentation == AudioPresentation.Lyrics) loadText(active.reference)
    }

    private fun setReadAlongSuspended(isSuspended: Boolean) {
        _state.update { if (it.isDrawerActive) it.copy(isReadAlongSuspended = isSuspended) else it }
    }

    private fun goBack() {
        val active = active ?: return
        when (active.presentation) {
            AudioPresentation.Lyrics -> close()
            AudioPresentation.Drawer -> if (active.controls == Controls.Expanded) toggleControls()
        }
    }

    private fun close() {
        val active = active ?: return
        val media = active.media
        val isChapterRequestPending = media is Media.Loading && load == null
        endSession()
        if (isChapterRequestPending) {
            checkAvailability(readerPassage.reference)
            return
        }
        render(
            ReaderLyricsPhase.Idle(
                when (media) {
                    is Media.Ready -> Availability.Playable(media.recording, active.narrators)
                    is Media.Loading -> Availability.Checking(hasPreviousAudio = true)
                    is Media.Failed -> Availability.Unavailable
                },
            ),
        )
    }

    private fun endSession() {
        transport.stop(ownerId)
        sleepJob?.cancel()
        chapterRequestJob?.cancel()
        chapterRequestJob = null
        pendingChapterRequestId = null
    }

    /**
     * Shows or hides the full controls. A drawer whose lookup failed closes the session instead: the toolbar hides Play
     * then, so nothing could bring a collapsed drawer back.
     */
    private fun toggleControls() {
        val active = active ?: return
        if (active.presentation == AudioPresentation.Drawer && active.media is Media.Failed) {
            close()
            return
        }
        val controls = if (active.controls == Controls.Expanded) Controls.Collapsed else Controls.Expanded
        render(active.copy(controls = controls))
    }

    private fun togglePlayback() {
        val active = active ?: return
        when (val media = active.media) {
            is Media.Loading -> {
                val intent =
                    if (media.intent == TransportIntent.Playing) TransportIntent.Paused else TransportIntent.Playing
                render(active.copy(media = media.copy(intent = intent)))
            }

            is Media.Ready -> {
                when {
                    media.isAwaitingNavigation -> {
                        withdrawPlayIntent()
                    }

                    isOwner && transport.state.value.isPlaybackRequested -> {
                        shouldAdvanceOnCompletion = false
                        transport.pause(ownerId)
                    }

                    isOwner -> {
                        shouldAdvanceOnCompletion = true
                        transport.resume(ownerId)
                    }

                    else -> {
                        val recording = media.recording
                        val position =
                            _state.value.positionMilliseconds.takeIf { it < recording.endMilliseconds }
                                ?: recording.startMilliseconds
                        start(recording, position, isSoundRequested = true)
                    }
                }
            }

            is Media.Failed -> {
                val generation = ++loadGeneration
                render(active.copy(media = Media.Loading(generation, TransportIntent.Playing)))
                startLoad(active.reference, generation)
            }
        }
    }

    private fun goToAdjacentChapter(isNext: Boolean) {
        val active = active ?: return
        val destination = (if (isNext) active.nextChapter else active.previousChapter) ?: return
        openChapter(active, destination, currentIntent(active))
    }

    private fun openChapter(
        active: ReaderLyricsPhase.Active,
        destination: BibleReference,
        intent: TransportIntent,
    ) {
        loadJob?.cancel()
        load = null
        transport.stop(ownerId)
        chapterRequestJob?.cancel()
        val requestId = ++chapterRequestId
        pendingChapterRequestId = requestId
        render(
            phase =
                active
                    .copy(
                        reference = destination,
                        media = Media.Loading(++loadGeneration, intent),
                        narrators = NarratorList.Partial(emptyList()),
                    ).withAdjacentChapters(),
            positionMilliseconds = 0L,
        )
        if (active.presentation == AudioPresentation.Lyrics) loadText(destination)
        passageHost.openChapter(destination)
        chapterRequestJob =
            viewModelScope.launch {
                val shown = passageHost.passages.first { it.reference == destination && !it.isNavigationPending }
                syncReader(shown, requestId)
            }
    }

    private fun currentIntent(active: ReaderLyricsPhase.Active): TransportIntent =
        when (val media = active.media) {
            is Media.Loading -> {
                media.intent
            }

            is Media.Ready -> {
                if (media.isAwaitingNavigation || (isOwner && transport.state.value.isPlaybackRequested)) {
                    TransportIntent.Playing
                } else {
                    TransportIntent.Paused
                }
            }

            is Media.Failed -> {
                TransportIntent.Paused
            }
        }

    private fun goToVerse(isNext: Boolean) {
        val state = _state.value
        val target = (if (isNext) state.nextVerse else state.previousVerse) ?: return
        seek(target.startMilliseconds)
    }

    private fun seekToFraction(fraction: Float) {
        val recording = active?.recording ?: return
        val span = (recording.endMilliseconds - recording.startMilliseconds).coerceAtLeast(0L)
        val position = recording.startMilliseconds + (fraction.coerceIn(0f, 1f) * span).roundToLong()
        seek(position)
    }

    private fun seek(position: Long) {
        val recording = active?.recording ?: return
        val clamped = position.coerceIn(recording.startMilliseconds, recording.endMilliseconds)
        _state.update { it.copy(seekCount = it.seekCount + 1, isReadAlongSuspended = false) }
        passageHost.onSeek()
        if (isOwner) transport.seek(ownerId, clamped)
        moveTo(clamped, transport.state.value)
    }

    private fun selectNarrator(id: String) {
        val active = active ?: return
        val media = active.media as? Media.Ready ?: return
        val recording = active.narrators.known.firstOrNull { it.id == id } ?: return
        val versionId = recording.reference.versionId
        val stableId = recording.stableId?.takeIf { it.isNotBlank() }
        if (stableId != null) {
            userSettingsRepository.readerAudioBibleStableId = stableId
            sessionNarrator = SessionNarrator.Retained(versionId, recording.id)
        } else {
            sessionNarrator = SessionNarrator.ExplicitWithoutStableId(versionId, recording.id)
        }
        if (recording == media.recording) return
        val verse = media.recording.displayedVerse(_state.value.positionMilliseconds)
        val position =
            verse
                ?.references
                ?.firstNotNullOfOrNull(recording::verseContaining)
                ?.startMilliseconds
                ?: recording.startMilliseconds
        val isPlaying = isOwner && transport.state.value.isPlaybackRequested
        render(
            phase = active.copy(media = media.copy(recording = recording)),
            positionMilliseconds = position,
        )
        if (isOwner) start(recording, position, isSoundRequested = isPlaying)
    }

    private fun retainSessionNarrator(
        versionId: Int,
        id: String,
    ) {
        if (sessionNarrator == SessionNarrator.ExplicitWithoutStableId(versionId, id)) return
        sessionNarrator = SessionNarrator.Retained(versionId, id)
    }

    private fun setSleepTimer(duration: Duration?) {
        val active = active ?: return
        if (!active.isWholeChapter) return
        sleepJob?.cancel()
        val generation = ++sleepGeneration
        if (duration == null) {
            render(active.copy(sleep = Sleep.Off))
            return
        }
        render(active.copy(sleep = Sleep.Armed(generation, duration, elapsedRealtime() + duration.inWholeMilliseconds)))
        sleepJob =
            viewModelScope.launch {
                delay(duration)
                expireSleep(generation)
            }
    }

    private fun expireSleepIfDue(): Boolean {
        val sleep = active?.sleep as? Sleep.Armed ?: return false
        if (sleep.deadlineElapsedRealtime > elapsedRealtime()) return false
        sleepJob?.cancel()
        expireSleep(sleep.generation)
        return true
    }

    private fun expireSleep(generation: Long) {
        val active = active ?: return
        val sleep = active.sleep as? Sleep.Armed ?: return
        if (sleep.generation != generation) return
        render(active.copy(sleep = Sleep.Off))
        withdrawPlayIntent()
        transport.pause(ownerId)
    }

    private fun start(
        recording: BibleAudioChapterRecording,
        position: Long,
        isSoundRequested: Boolean,
    ) {
        val generation = (active?.media as? Media.Ready)?.generation ?: return
        shouldAdvanceOnCompletion = isSoundRequested
        transport.play(recording, position, isSoundRequested, ownerId, scopeId) {
            onCompleted(generation, recording)
        }
    }

    private fun onCompleted(
        generation: Long,
        recording: BibleAudioChapterRecording,
    ) {
        val active = active ?: return
        val media = active.media as? Media.Ready ?: return
        if (media.generation != generation || media.recording != recording) return
        moveTo(recording.endMilliseconds, transport.state.value)
        if (expireSleepIfDue() || !shouldAdvanceOnCompletion) return
        if (readerPassage.isNavigationPending) {
            render(active.copy(media = media.copy(isAwaitingNavigation = true)))
        } else {
            playNextChapter()
        }
    }

    /** Opens the chapter after the session's and plays it, or does nothing at the end of the Bible or for a range. */
    private fun playNextChapter() {
        val active = active ?: return
        val next = active.nextChapter ?: return
        openChapter(active, next, TransportIntent.Playing)
    }

    /**
     * Withdraws the wish to hear a chapter that is still loading, one that ended while the reader was moving elsewhere,
     * and the chapter after the one playing. Audio already playing keeps playing.
     */
    private fun withdrawPlayIntent() {
        shouldAdvanceOnCompletion = false
        val active = active ?: return
        val media =
            when (val media = active.media) {
                is Media.Loading -> media.copy(intent = TransportIntent.Paused)
                is Media.Ready -> media.copy(isAwaitingNavigation = false)
                is Media.Failed -> media
            }
        if (media != active.media) render(active.copy(media = media))
    }

    private fun loadText(reference: BibleReference) {
        val chapter = reference.wholeChapter
        if (chapter == textChapter) return
        textJob?.cancel()
        textChapter = null
        _state.update { it.copy(chapterText = null, isTextFailed = false) }
        textJob =
            viewModelScope.launch {
                val texts =
                    try {
                        verseTexts(chapter)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                if (texts == null) {
                    _state.update { it.copy(isTextFailed = true) }
                    return@launch
                }
                textChapter = chapter
                _state.update { it.copy(chapterText = LyricsChapterText(chapter, texts)) }
            }
    }

    private fun moveTo(
        positionMilliseconds: Long,
        transportState: BibleAudioTransport.State,
    ) {
        render(
            phase = _state.value.phase,
            positionMilliseconds = positionMilliseconds,
            transportState = transportState,
        )
    }

    private fun render(
        phase: ReaderLyricsPhase,
        positionMilliseconds: Long = _state.value.positionMilliseconds,
        transportState: BibleAudioTransport.State = transport.state.value,
    ) {
        val verse = (phase as? ReaderLyricsPhase.Active)?.recording?.displayedVerse(positionMilliseconds)
        _state.update {
            it.copy(
                phase = phase,
                displayedVerse = verse,
                isRightToLeft = readerPassage.version?.isRightToLeft == true,
                showsPause = showsPauseFor(phase, transportState),
                positionMilliseconds = positionMilliseconds,
                isReadAlongSuspended = it.isReadAlongSuspended && it.phase.isSameSessionChapterAs(phase),
            )
        }
    }

    /** Whether this phase and [other] are both an audio drawer session on the same chapter and version. */
    private fun ReaderLyricsPhase.isSameSessionChapterAs(other: ReaderLyricsPhase): Boolean =
        this is ReaderLyricsPhase.Active &&
            other is ReaderLyricsPhase.Active &&
            presentation == AudioPresentation.Drawer &&
            other.presentation == AudioPresentation.Drawer &&
            reference == other.reference

    private fun showsPauseFor(
        phase: ReaderLyricsPhase,
        transportState: BibleAudioTransport.State,
    ): Boolean {
        val isCurrentOwner = transportState.activeOwnerId == ownerId
        return when (val media = (phase as? ReaderLyricsPhase.Active)?.media) {
            is Media.Loading -> media.intent == TransportIntent.Playing
            is Media.Ready -> media.isAwaitingNavigation || (isCurrentOwner && transportState.isPlaybackRequested)
            is Media.Failed, null -> false
        }
    }

    private fun narrators(
        found: List<BibleAudioChapterRecording>,
        isSettled: Boolean,
    ): NarratorList = if (isSettled) NarratorList.Settled(found) else NarratorList.Partial(found)

    private fun ReaderLyricsPhase.Active.withAdjacentChapters(): ReaderLyricsPhase.Active =
        if (isWholeChapter) {
            copy(
                nextChapter = bibleReaderRepository.nextChapter(readerPassage.version, reference),
                previousChapter = bibleReaderRepository.previousChapter(readerPassage.version, reference),
            )
        } else {
            copy(nextChapter = null, previousChapter = null)
        }

    /** Expands a drawer whose lookup failed, since the toolbar hides Play then and only the drawer can retry it. */
    private fun ReaderLyricsPhase.Active.withReachableRetry(): ReaderLyricsPhase.Active =
        if (presentation == AudioPresentation.Drawer && media is Media.Failed) {
            copy(controls = Controls.Expanded)
        } else {
            this
        }

    private data class Load(
        val reference: BibleReference?,
        val generation: Long,
    )

    private sealed interface SessionNarrator {
        val versionId: Int
        val id: String

        data class Retained(
            override val versionId: Int,
            override val id: String,
        ) : SessionNarrator

        data class ExplicitWithoutStableId(
            override val versionId: Int,
            override val id: String,
        ) : SessionNarrator
    }

    /**
     * The plain text of each verse in [chapter], keyed by verse number.
     */
    data class LyricsChapterText(
        val chapter: BibleReference,
        val verseTexts: Map<Int, String>,
    ) {
        /** The text of [verse], or the whole chapter when [verse] is `null`, as for a recording with no timings. */
        fun text(verse: BibleAudioVerse?): String =
            if (verse == null) {
                verseTexts.values.joinToString(" ")
            } else {
                verse.references.mapNotNull { verseTexts[it.verseStart] }.joinToString(" ")
            }
    }

    /**
     * What Lyrics, the audio drawer, and the reader's Play button show.
     *
     * @property chapterText The text of the chapter Lyrics shows, or `null` while it loads.
     * @property displayedVerse The verse playback is in. It changes only when playback reaches another verse.
     * @property isRightToLeft Whether the Bible version reads right to left.
     * @property isTextFailed Whether the latest chapter text request failed.
     * @property showsPause Whether the play/pause button shows Pause.
     * @property positionMilliseconds Where playback is in the chapter audio.
     * @property seekCount How many times the listener moved playback by the scrubber or a verse step. It only grows,
     *     so a change means a jump rather than playback moving on.
     * @property isReadAlongSuspended Whether the reader scrolled or jumped away from the narrated verse, so the text no
     *     longer follows it. A seek, another chapter or version, a move to Lyrics, and the end of the session clear it.
     */
    data class State(
        val phase: ReaderLyricsPhase = ReaderLyricsPhase.Idle(Availability.Checking()),
        val chapterText: LyricsChapterText? = null,
        val displayedVerse: BibleAudioVerse? = null,
        val isRightToLeft: Boolean = false,
        val isTextFailed: Boolean = false,
        val showsPause: Boolean = false,
        val positionMilliseconds: Long = 0L,
        val seekCount: Int = 0,
        val isReadAlongSuspended: Boolean = false,
    ) {
        /** Whether Lyrics is open over the reader. */
        val isLyricsOpen: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.presentation == AudioPresentation.Lyrics

        /** Whether the audio drawer has a session, whether the drawer is expanded or collapsed. */
        val isDrawerActive: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.presentation == AudioPresentation.Drawer

        /** Whether the audio drawer shows. */
        val isDrawerExpanded: Boolean
            get() = isDrawerActive && (phase as? ReaderLyricsPhase.Active)?.controls == Controls.Expanded

        /** Whether the audio drawer has a session but is out of sight. */
        val isDrawerCollapsed: Boolean
            get() = isDrawerActive && (phase as? ReaderLyricsPhase.Active)?.controls == Controls.Collapsed

        /** Whether the reader offers to open a session. */
        val showsOpenButton: Boolean
            get() = (phase as? ReaderLyricsPhase.Idle)?.availability is Availability.Playable

        /**
         * How the reader's Play button shows. While a chapter is looked up it stays in place, disabled, when the
         * chapter before it had audio, and stays hidden when that chapter had none.
         */
        val playButtonState: PlayButtonState
            get() =
                when (phase) {
                    is ReaderLyricsPhase.Idle -> {
                        when (phase.availability) {
                            is Availability.Playable -> {
                                PlayButtonState.Enabled
                            }

                            is Availability.Checking -> {
                                if (phase.availability.hasPreviousAudio) {
                                    PlayButtonState.Disabled
                                } else {
                                    PlayButtonState.Hidden
                                }
                            }

                            is Availability.Unavailable -> {
                                PlayButtonState.Hidden
                            }
                        }
                    }

                    is ReaderLyricsPhase.Active -> {
                        when (phase.media) {
                            is Media.Ready -> PlayButtonState.Enabled
                            is Media.Loading -> PlayButtonState.Disabled
                            is Media.Failed -> PlayButtonState.Hidden
                        }
                    }
                }

        /** Whether the reader's toolbars show Play, enabled or not. */
        val showsPlayButton: Boolean
            get() = playButtonState != PlayButtonState.Hidden

        /** Whether the reader's Play button can be pressed. */
        val isPlayButtonEnabled: Boolean
            get() = playButtonState == PlayButtonState.Enabled

        /** Whether the text area shows an error because either the chapter text or chapter audio lookup failed. */
        val showsErrorText: Boolean
            get() = isTextFailed || isAudioLookupFailed

        /** Whether looking up the open chapter's audio failed. Play retries it. */
        val isAudioLookupFailed: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.media is Media.Failed

        /** Whether the open session is on a whole chapter, which has chapter controls and a sleep timer. */
        val isWholeChapter: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.isWholeChapter == true

        /** Whether the recording times its verses, so the verse controls show. */
        val showsVerseControls: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.showsVerseControls == true

        /** The recording that plays, or `null` while none is ready. */
        val recording: BibleAudioChapterRecording?
            get() = (phase as? ReaderLyricsPhase.Active)?.recording

        /** Whether the displayed text is the whole chapter rather than a single timed verse. */
        val isWholeChapterText: Boolean
            get() = displayedVerse == null

        /** Whether the verse step buttons and scrubber are enabled. */
        val isVerseStepEnabled: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.media is Media.Ready

        /** Whether the attribution info button shows. */
        val showsAttributionButton: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.recording != null

        /** Whether the Lyrics controls are collapsed. */
        val isControlsCollapsed: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.controls == Controls.Collapsed

        /** Whether the previous chapter button is enabled. */
        val isPreviousChapterEnabled: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.previousChapter != null

        /** Whether the next chapter button is enabled. */
        val isNextChapterEnabled: Boolean
            get() = (phase as? ReaderLyricsPhase.Active)?.nextChapter != null

        /** How far playback is through the current recording's span, from `0f` to `1f`. */
        val progressFraction: Float
            get() {
                val recording = (phase as? ReaderLyricsPhase.Active)?.recording ?: return 0f
                val span = (recording.endMilliseconds - recording.startMilliseconds).coerceAtLeast(1L)
                return ((positionMilliseconds - recording.startMilliseconds).toFloat() / span).coerceIn(0f, 1f)
            }

        /** The timed verse after [displayedVerse], or `null` at the end or without timings. */
        val nextVerse: BibleAudioVerse?
            get() = adjacentVerse(isNext = true)

        /** The timed verse before [displayedVerse], or `null` at the start or without timings. */
        val previousVerse: BibleAudioVerse?
            get() = adjacentVerse(isNext = false)

        /** Contiguous verse ranges for [previousVerse], empty when there is no previous verse. */
        val previousVerseRanges: List<IntRange>
            get() = verseRanges(previousVerse)

        /** Contiguous verse ranges for [nextVerse], empty when there is no next verse. */
        val nextVerseRanges: List<IntRange>
            get() = verseRanges(nextVerse)

        /** The narrators available for the current chapter, with the playing one marked selected. */
        val narratorChoices: List<NarratorChoice>
            get() {
                val active = phase as? ReaderLyricsPhase.Active ?: return emptyList()
                val selectedId = active.recording?.id ?: return emptyList()
                return active.narrators.known.map { recording ->
                    NarratorChoice(
                        id = recording.id,
                        title = recording.title,
                        isDramatized = recording.isDramatized,
                        isSelected = recording.id == selectedId,
                    )
                }
            }

        /** Whether the narrator switcher button shows. */
        val showsNarratorButton: Boolean
            get() = narratorChoices.size >= 2

        /** The sleep timer options (Off followed by each duration), with the active choice marked armed. */
        val sleepTimerChoices: List<SleepTimerChoice>
            get() {
                val active = phase as? ReaderLyricsPhase.Active ?: return emptyList()
                val armedDuration: Duration? = (active.sleep as? Sleep.Armed)?.duration
                return (listOf(null) + sleepTimerOptions).map { duration: Duration? ->
                    SleepTimerChoice(duration = duration, isArmed = armedDuration == duration)
                }
            }

        /** The text to show for [displayedVerse], or `null` while the chapter's text loads. */
        val lyricsText: String?
            get() {
                val active = phase as? ReaderLyricsPhase.Active ?: return null
                val text = chapterText?.takeIf { it.chapter == active.reference.wholeChapter } ?: return null
                return if (active.recording == null) null else text.text(displayedVerse)
            }

        /**
         * The verse Read Along marks in the reader's text while it shows [chapter], or `null` when the audio drawer has
         * no session ready to play, the session is on another chapter, or the recording has no timings.
         */
        fun readAlongVerse(chapter: BibleReference): BibleAudioVerse? {
            val active = phase as? ReaderLyricsPhase.Active ?: return null
            val isMarked =
                isDrawerActive && isPlayButtonEnabled && active.reference.wholeChapter == chapter.wholeChapter
            return if (isMarked) displayedVerse else null
        }

        private fun adjacentVerse(isNext: Boolean): BibleAudioVerse? {
            val verse = displayedVerse ?: return null
            return (phase as? ReaderLyricsPhase.Active)?.recording?.adjacentVerse(verse, isNext)
        }
    }

    /** What Lyrics, the audio drawer, and the reader ask of the session. */
    sealed interface Action {
        /**
         * Open a session on the reader's chapter and play it from its start. While the audio drawer has a session, expand
         * or collapse the drawer instead and leave playback as it is.
         */
        data object Open : Action

        /** Close Lyrics and stop its audio, or collapse the audio drawer and leave its audio as it is. */
        data object Back : Action

        /** Show or hide the full controls. */
        data object ToggleControls : Action

        /** Play or pause. */
        data object TogglePlayback : Action

        /** Move to the next chapter, or the previous one when [isNext] is `false`. */
        data class GoToAdjacentChapter(
            val isNext: Boolean,
        ) : Action

        /** Move to the next timed verse, or the previous one when [isNext] is `false`. */
        data class GoToVerse(
            val isNext: Boolean,
        ) : Action

        /** Move playback to [fraction] (`0f` to `1f`) of the chapter audio's span. */
        data class Seek(
            val fraction: Float,
        ) : Action

        /** Play the recording with [id] from the verse that shows. */
        data class SelectNarrator(
            val id: String,
        ) : Action

        /** Pause playback after [duration], or turn the timer off when it is `null`. */
        data class SetSleepTimer(
            val duration: Duration?,
        ) : Action

        /** The screen left, as when the app stopped other than for a configuration change. Ends either session. */
        data object Release : Action

        /** Updates the host's [selection] used for subsequent audio lookups. */
        data class UpdateAudioBibleSelection(
            val selection: AudioBibleSelection?,
        ) : Action

        /** Updates how the host presents audio. An open session moves to [audioMode] and plays on. */
        data class UpdateAudioMode(
            val audioMode: BibleReaderAudioMode,
        ) : Action

        /**
         * Records whether the text has stopped following the narrated verse. Ignored unless the audio drawer has a
         * session.
         */
        data class SetReadAlongSuspended(
            val isSuspended: Boolean,
        ) : Action
    }
}

private val BibleReaderAudioMode.presentation: AudioPresentation
    get() = if (this == BibleReaderAudioMode.Drawer) AudioPresentation.Drawer else AudioPresentation.Lyrics

private val BibleReference.wholeChapter: BibleReference
    get() = BibleReference(versionId, bookUSFM, chapter)

private fun verseRanges(verse: BibleAudioVerse?): List<IntRange> {
    val numbers =
        verse
            ?.references
            ?.flatMap { ref ->
                val start = ref.verseStart ?: return@flatMap emptyList()
                val end = (ref.verseEnd ?: start).coerceAtLeast(start)
                (start..end).toList()
            }?.distinct()
            ?.sorted()
            .orEmpty()
    if (numbers.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    var rangeStart = numbers.first()
    var rangeEnd = rangeStart
    for (i in 1 until numbers.size) {
        val number = numbers[i]
        if (number == rangeEnd + 1) {
            rangeEnd = number
        } else {
            ranges += rangeStart..rangeEnd
            rangeStart = number
            rangeEnd = number
        }
    }
    ranges += rangeStart..rangeEnd
    return ranges
}
