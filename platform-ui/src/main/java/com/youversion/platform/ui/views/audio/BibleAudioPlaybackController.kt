package com.youversion.platform.ui.views.audio

import android.content.Context
import com.youversion.platform.core.di.PlatformKoinGraph
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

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
        /** A clip became audible for the first time. */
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
 * Plays one Bible audio clip at a time, for one owner, such as a `BibleCard` or the reader.
 *
 * Starting a clip for another owner stops the clip that was playing. Call every function on the main thread.
 */
internal class BibleAudioPlaybackController(
    private val playerFactory: BibleAudioPlayerFactory,
) : BibleAudioTransport {
    private val mutableState = MutableStateFlow(BibleAudioTransport.State())
    private val mutableEvents = MutableSharedFlow<BibleAudioPlaybackEvent>(extraBufferCapacity = EVENT_BUFFER_SIZE)
    private var session: Session? = null

    override val state: StateFlow<BibleAudioTransport.State> = mutableState.asStateFlow()

    /** Each start, pause, resume, completion, and stop, in order. */
    val events: SharedFlow<BibleAudioPlaybackEvent> = mutableEvents.asSharedFlow()

    /**
     * Pauses [ownerId]'s playing clip, plays its paused [clip] on, or plays [clip] from its start.
     *
     * Tapping before the audio starts cancels it. Playing a new clip first stops any other owner's. [onStarted] is
     * called each time audio starts or resumes, and [onStopped] each time audio that started pauses, ends, or stops.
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
            when {
                !mutableState.value.isPlaybackRequested -> resume(current)
                current.hasPlayed -> pause(current)
                else -> endPlayback()
            }
            return
        }
        endPlayback()
        if (session != null) return
        val started = Session(ownerId, scopeId, clip, onStarted, onStopped, onCompleted = null)
        session = started
        mutableState.value =
            BibleAudioTransport.State(activeOwnerId = ownerId, phase = BibleAudioPlaybackPhase.Preparing)
        started.player.start(clip.startMilliseconds, isSoundRequested = true)
    }

    override fun play(
        recording: BibleAudioChapterRecording,
        positionMilliseconds: Long,
        isSoundRequested: Boolean,
        ownerId: String,
        scopeId: String,
        onCompleted: () -> Unit,
    ) {
        endPlayback()
        if (session != null) return
        val clip = recording.clip
        val startMilliseconds = positionMilliseconds.coerceIn(clip.startMilliseconds, clip.endMilliseconds)
        val started = Session(ownerId, scopeId, clip, onStarted = null, onStopped = null, onCompleted = onCompleted)
        session = started
        mutableState.value =
            BibleAudioTransport.State(
                activeOwnerId = ownerId,
                phase = if (isSoundRequested) BibleAudioPlaybackPhase.Preparing else BibleAudioPlaybackPhase.Paused,
                progress = clip.progress(startMilliseconds),
                positionMilliseconds = startMilliseconds,
            )
        started.player.start(startMilliseconds, isSoundRequested)
    }

    override fun pause(ownerId: String) {
        val current = session ?: return
        if (current.ownerId == ownerId && mutableState.value.isPlaybackRequested) pause(current)
    }

    override fun resume(ownerId: String) {
        val current = session ?: return
        if (current.ownerId == ownerId && mutableState.value.phase == BibleAudioPlaybackPhase.Paused) resume(current)
    }

    override fun seek(
        ownerId: String,
        positionMilliseconds: Long,
    ) {
        val current = session ?: return
        if (current.ownerId != ownerId) return
        val clip = current.clip
        val seekMilliseconds = positionMilliseconds.coerceIn(clip.startMilliseconds, clip.endMilliseconds)
        current.seekPlayback(seekMilliseconds)
        mutableState.value =
            mutableState.value.copy(progress = clip.progress(seekMilliseconds), positionMilliseconds = seekMilliseconds)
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

    override fun stop(ownerId: String) {
        if (session?.ownerId == ownerId) endPlayback()
    }

    /** Stops the clip that was started in [scopeId]. A clip from another scope keeps playing. */
    fun stopScope(scopeId: String) {
        if (session?.scopeId == scopeId) endPlayback()
    }

    private fun pause(current: Session) {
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
        current.resumePlayback()
    }

    private fun onPlaying(current: Session) {
        val phase = mutableState.value.phase
        if (phase == BibleAudioPlaybackPhase.Paused) current.player.pause()
        if (phase != BibleAudioPlaybackPhase.Preparing) return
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
                progress = clip.progress(clampedMilliseconds),
                positionMilliseconds = clampedMilliseconds,
            )
    }

    private fun onCompleted(current: Session) {
        val shouldReportStop = mutableState.value.phase == BibleAudioPlaybackPhase.Playing
        session = null
        current.releasePlayback()
        mutableState.value = BibleAudioTransport.State()
        mutableEvents.tryEmit(BibleAudioPlaybackEvent(current.ownerId, BibleAudioPlaybackEvent.Type.Completed))
        if (shouldReportStop) current.onStopped?.invoke()
        current.onCompleted?.invoke()
    }

    private fun endPlayback() {
        val ended = session ?: return
        val shouldReportStop = mutableState.value.phase == BibleAudioPlaybackPhase.Playing
        session = null
        ended.releasePlayback()
        mutableState.value = BibleAudioTransport.State()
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
        val onCompleted: (() -> Unit)?,
    ) : BibleAudioPlayerListener {
        var player: BibleAudioPlayer = playerFactory.create(clip, this)
        var hasPlayed = false
        private var playerEnded = false

        private val isActive: Boolean
            get() = session === this

        fun resumePlayback() {
            val position = mutableState.value.positionMilliseconds ?: clip.startMilliseconds
            if (playerEnded) {
                replacePlayer(position, isSoundRequested = true)
            } else {
                player.resume()
            }
        }

        fun seekPlayback(positionMilliseconds: Long) {
            if (playerEnded) {
                replacePlayer(positionMilliseconds, isSoundRequested = false)
            } else {
                player.seekTo(positionMilliseconds)
            }
        }

        fun releasePlayback() {
            if (playerEnded) return
            player.release()
            playerEnded = true
        }

        private fun replacePlayer(
            positionMilliseconds: Long,
            isSoundRequested: Boolean,
        ) {
            releasePlayback()
            player = playerFactory.create(clip, this)
            playerEnded = false
            player.start(positionMilliseconds, isSoundRequested)
        }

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
            if (!isActive) return
            if (mutableState.value.isPlaybackRequested) onCompleted(this) else releasePlayback()
        }

        override fun onError() {
            if (isActive) endPlayback()
        }
    }

    private fun BibleAudioClip.progress(positionMilliseconds: Long): Float =
        (positionMilliseconds - startMilliseconds).toFloat() / durationMilliseconds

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
