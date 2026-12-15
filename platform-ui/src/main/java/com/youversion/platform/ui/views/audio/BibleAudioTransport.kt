package com.youversion.platform.ui.views.audio

import android.content.Context
import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.coroutines.flow.StateFlow

/** Where the active clip's playback is. */
@PlatformInternalApi
public enum class BibleAudioPlaybackPhase {
    /** Nothing is playing. */
    Idle,

    /** Audio was asked for, and it has not started yet. */
    Preparing,

    /** The audio is playing. */
    Playing,

    /** The audio is paused and keeps its position. */
    Paused,
}

/**
 * The one Bible audio player every card and reader in the app shares.
 *
 * One owner plays at a time: starting audio for an owner stops any other owner's. Call every function on the main
 * thread.
 */
@PlatformInternalApi
public interface BibleAudioTransport {
    /** The active owner's playback. */
    public val state: StateFlow<State>

    /**
     * Stops any audio playing, then loads [recording] for [ownerId] at [positionMilliseconds].
     *
     * The position is kept inside the recording's span. When [isSoundRequested] is `false` the audio is prepared
     * paused and stays silent until [resume].
     *
     * @param scopeId The scope that also stops this audio.
     * @param onCompleted Called once if the recording plays to its end for [ownerId].
     */
    public fun play(
        recording: BibleAudioChapterRecording,
        positionMilliseconds: Long,
        isSoundRequested: Boolean,
        ownerId: String,
        scopeId: String,
        onCompleted: () -> Unit,
    )

    /**
     * Pauses [ownerId]'s audio and keeps its position, including audio that has not started yet, so it stays silent
     * when it becomes ready. Does nothing for another owner.
     */
    public fun pause(ownerId: String)

    /** Plays [ownerId]'s paused audio on from its position. Does nothing for another owner. */
    public fun resume(ownerId: String)

    /**
     * Moves [ownerId]'s audio to [positionMilliseconds], kept inside its span, and leaves it playing or paused as it
     * was. Does nothing for another owner.
     */
    public fun seek(
        ownerId: String,
        positionMilliseconds: Long,
    )

    /** Stops [ownerId]'s audio. Another owner's audio keeps playing. */
    public fun stop(ownerId: String)

    /**
     * The active owner's playback.
     *
     * @property activeOwnerId The owner whose audio is loaded, or `null` when nothing is.
     * @property phase Where the audio's playback is.
     * @property progress How far through the span playback is, from `0` to `1`, or `null` before it starts.
     * @property positionMilliseconds Where playback is in the chapter audio, or `null` before it starts.
     */
    @PlatformInternalApi
    public class State(
        public val activeOwnerId: String? = null,
        public val phase: BibleAudioPlaybackPhase = BibleAudioPlaybackPhase.Idle,
        public val progress: Float? = null,
        public val positionMilliseconds: Long? = null,
    ) {
        /** Whether the owner asked to hear audio that has not paused or ended, so its button shows Pause. */
        public val isPlaybackRequested: Boolean
            get() = phase == BibleAudioPlaybackPhase.Preparing || phase == BibleAudioPlaybackPhase.Playing

        internal fun copy(
            phase: BibleAudioPlaybackPhase = this.phase,
            progress: Float? = this.progress,
            positionMilliseconds: Long? = this.positionMilliseconds,
        ): State = State(activeOwnerId, phase, progress, positionMilliseconds)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is State) return false
            return activeOwnerId == other.activeOwnerId &&
                phase == other.phase &&
                progress == other.progress &&
                positionMilliseconds == other.positionMilliseconds
        }

        override fun hashCode(): Int {
            var result = activeOwnerId.hashCode()
            result = 31 * result + phase.hashCode()
            result = 31 * result + progress.hashCode()
            result = 31 * result + positionMilliseconds.hashCode()
            return result
        }

        override fun toString(): String =
            "State(activeOwnerId=$activeOwnerId, phase=$phase, progress=$progress, " +
                "positionMilliseconds=$positionMilliseconds)"
    }

    /** Finds the shared transport. */
    @PlatformInternalApi
    public companion object {
        /** The transport every card and reader shares, the same instance a `BibleCard` plays through. */
        public fun current(context: Context): BibleAudioTransport = BibleAudioPlaybackController.current(context)
    }
}
