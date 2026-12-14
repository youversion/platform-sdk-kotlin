package com.youversion.platform.ui.views.audio

import android.content.Context
import com.youversion.platform.core.di.PlatformKoinGraph
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the active clip's playback is. */
internal enum class BibleAudioPlaybackPhase {
    /** Nothing is playing. */
    Idle,

    /** Play was tapped, and the audio has not started yet. */
    Preparing,

    /** The audio is playing. */
    Playing,

    /** The audio is paused and keeps its position. */
    Paused,
}

/**
 * A change in an owner's playback.
 *
 * @property ownerId The owner whose playback changed.
 * @property type What changed.
 */
internal data class BibleAudioPlaybackEvent(
    val ownerId: String,
    val type: Type,
) {
    /** What changed in an owner's playback. */
    enum class Type {
        /** A clip started playing from its start. */
        Started,

        /** Playing audio paused, by the user or another app. */
        Paused,

        /** Paused audio played on. */
        Resumed,

        /** The clip played to its end. */
        Completed,

        /** Audio that had played was stopped before its end, or failed. */
        Stopped,
    }
}

/**
 * Plays one Bible audio clip at a time, for one owner, such as a `BibleCard`.
 *
 * Starting a clip for another owner stops the clip that was playing. Call every function on the main thread.
 */
internal class BibleAudioPlaybackController(
    private val playerFactory: BibleAudioPlayerFactory,
) {
    /**
     * The active owner's playback.
     *
     * @property activeOwnerId The owner whose clip is loaded, or `null` when nothing is.
     * @property phase Where the clip's playback is.
     * @property progress How far through the clip playback is, from `0` to `1`, or `null` before it starts.
     * @property positionMilliseconds Where playback is in the chapter audio, or `null` before it starts.
     */
    data class State(
        val activeOwnerId: String? = null,
        val phase: BibleAudioPlaybackPhase = BibleAudioPlaybackPhase.Idle,
        val progress: Float? = null,
        val positionMilliseconds: Long? = null,
    ) {
        /** Whether the owner asked to hear audio that has not paused or ended, so its button shows Pause. */
        val isPlaybackRequested: Boolean
            get() = phase == BibleAudioPlaybackPhase.Preparing || phase == BibleAudioPlaybackPhase.Playing
    }

    private val mutableState = MutableStateFlow(State())
    private val mutableEvents = MutableSharedFlow<BibleAudioPlaybackEvent>(extraBufferCapacity = EVENT_BUFFER_SIZE)
    private var session: Session? = null

    /** The active owner's playback. */
    val state: StateFlow<State> = mutableState.asStateFlow()

    /** Each start, pause, resume, completion, and stop, in order. */
    val events: SharedFlow<BibleAudioPlaybackEvent> = mutableEvents.asSharedFlow()

    /**
     * Pauses [ownerId]'s playing clip, plays its paused [clip] on, or plays [clip] from its start.
     *
     * Playing a new clip first stops any other owner's. [onStarted] is called each time audio starts or resumes, and
     * [onStopped] each time audio that started pauses, ends, or stops.
     *
     * @param scopeId The scope whose [stopScope] also stops this clip.
     */
    fun toggle(
        clip: BibleAudioClip,
        ownerId: String,
        scopeId: String,
        onStarted: (() -> Unit)?,
        onStopped: (() -> Unit)?,
    ) {
        val current = session
        if (current != null && current.ownerId == ownerId && current.clip == clip) {
            current.onStarted = onStarted
            current.onStopped = onStopped
            if (mutableState.value.isPlaybackRequested) pause(current) else resume(current)
            return
        }
        endPlayback()
        if (session != null) return
        val started = Session(ownerId, scopeId, clip, onStarted, onStopped)
        session = started
        mutableState.value = State(activeOwnerId = ownerId, phase = BibleAudioPlaybackPhase.Preparing)
        started.player.start()
    }

    /**
     * Replaces [ownerId]'s start and stop callbacks when that owner is the one playing.
     *
     * Playback is left as it is. A card that returns to the screen uses this so later pause, completion, and stop
     * call the callbacks from the composition that is showing.
     */
    fun replaceCallbacks(
        ownerId: String,
        onStarted: (() -> Unit)?,
        onStopped: (() -> Unit)?,
    ) {
        val current = session ?: return
        if (current.ownerId != ownerId) return
        current.onStarted = onStarted
        current.onStopped = onStopped
    }

    /** Stops [ownerId]'s clip. Another owner's clip keeps playing. */
    fun stop(ownerId: String) {
        if (session?.ownerId == ownerId) endPlayback()
    }

    /** Stops the clip that was started in [scopeId]. A clip from another scope keeps playing. */
    fun stopScope(scopeId: String) {
        if (session?.scopeId == scopeId) endPlayback()
    }

    private fun pause(current: Session) {
        if (!current.hasPlayed) {
            endPlayback()
            return
        }
        val shouldReportPause = mutableState.value.phase == BibleAudioPlaybackPhase.Playing
        current.player.pause()
        mutableState.value = mutableState.value.copy(phase = BibleAudioPlaybackPhase.Paused)
        if (shouldReportPause) {
            mutableEvents.tryEmit(BibleAudioPlaybackEvent(current.ownerId, BibleAudioPlaybackEvent.Type.Paused))
            current.onStopped?.invoke()
        }
    }

    private fun resume(current: Session) {
        mutableState.value = mutableState.value.copy(phase = BibleAudioPlaybackPhase.Preparing)
        current.player.resume()
    }

    private fun onPlaying(current: Session) {
        if (mutableState.value.phase != BibleAudioPlaybackPhase.Preparing) return
        val type = if (current.hasPlayed) BibleAudioPlaybackEvent.Type.Resumed else BibleAudioPlaybackEvent.Type.Started
        current.hasPlayed = true
        mutableState.value =
            mutableState.value.copy(
                phase = BibleAudioPlaybackPhase.Playing,
                progress = mutableState.value.progress ?: 0f,
                positionMilliseconds = mutableState.value.positionMilliseconds ?: current.clip.startMilliseconds,
            )
        mutableEvents.tryEmit(BibleAudioPlaybackEvent(current.ownerId, type))
        current.onStarted?.invoke()
    }

    private fun onPositionChanged(
        current: Session,
        positionMilliseconds: Long,
    ) {
        if (mutableState.value.phase != BibleAudioPlaybackPhase.Playing) return
        val clip = current.clip
        val clampedMilliseconds = positionMilliseconds.coerceIn(clip.startMilliseconds, clip.endMilliseconds)
        mutableState.value =
            mutableState.value.copy(
                progress = (clampedMilliseconds - clip.startMilliseconds).toFloat() / clip.durationMilliseconds,
                positionMilliseconds = clampedMilliseconds,
            )
    }

    private fun onCompleted(current: Session) {
        val shouldReportStop = mutableState.value.phase == BibleAudioPlaybackPhase.Playing
        session = null
        current.player.release()
        mutableState.value = State()
        mutableEvents.tryEmit(BibleAudioPlaybackEvent(current.ownerId, BibleAudioPlaybackEvent.Type.Completed))
        if (shouldReportStop) current.onStopped?.invoke()
    }

    private fun endPlayback() {
        val ended = session ?: return
        val shouldReportStop = mutableState.value.phase == BibleAudioPlaybackPhase.Playing
        session = null
        ended.player.release()
        mutableState.value = State()
        if (ended.hasPlayed) {
            mutableEvents.tryEmit(BibleAudioPlaybackEvent(ended.ownerId, BibleAudioPlaybackEvent.Type.Stopped))
        }
        if (shouldReportStop) ended.onStopped?.invoke()
    }

    private inner class Session(
        val ownerId: String,
        val scopeId: String,
        val clip: BibleAudioClip,
        var onStarted: (() -> Unit)?,
        var onStopped: (() -> Unit)?,
    ) : BibleAudioPlayerListener {
        val player: BibleAudioPlayer = playerFactory.create(clip, this)
        var hasPlayed = false

        private val isActive: Boolean
            get() = session === this

        override fun onPlaying() {
            if (isActive) onPlaying(this)
        }

        override fun onPausedExternally() {
            if (isActive && mutableState.value.isPlaybackRequested) pause(this)
        }

        override fun onPositionChanged(positionMilliseconds: Long) {
            if (isActive) onPositionChanged(this, positionMilliseconds)
        }

        override fun onCompleted() {
            if (isActive) onCompleted(this)
        }

        override fun onError() {
            if (isActive) endPlayback()
        }
    }

    companion object {
        private const val EVENT_BUFFER_SIZE = 64
        private var shared: BibleAudioPlaybackController? = null

        /**
         * The controller every card shares: one that Koin provides, as tests do, or else one that plays with Media3
         * and is created with [context]'s application context on first use.
         */
        fun current(context: Context): BibleAudioPlaybackController =
            koinController()
                ?: shared
                ?: BibleAudioPlaybackController(ExoPlayerBibleAudioPlayerFactory(context.applicationContext))
                    .also { shared = it }

        private fun koinController(): BibleAudioPlaybackController? =
            try {
                PlatformKoinGraph.koinApplication.koin.getOrNull<BibleAudioPlaybackController>()
            } catch (e: IllegalStateException) {
                null
            }
    }
}
