package com.youversion.platform.reader.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import kotlin.time.Duration

/** Whether Lyrics is open, and what it is playing when it is. */
internal sealed interface ReaderLyricsPhase {
    /** Lyrics is closed, and [availability] says whether the reader's chapter can open it. */
    data class Idle(
        val availability: Availability,
    ) : ReaderLyricsPhase

    /**
     * Lyrics is open on [reference].
     *
     * @property nextChapter The chapter after [reference], or `null` at the end of the Bible.
     * @property previousChapter The chapter before [reference], or `null` at the start of the Bible.
     */
    data class Active(
        val reference: BibleReference,
        val controls: Controls,
        val media: Media,
        val narrators: NarratorList,
        val sleep: Sleep,
        val nextChapter: BibleReference?,
        val previousChapter: BibleReference?,
    ) : ReaderLyricsPhase {
        /** Whether [reference] is a whole chapter, which has chapter controls and a sleep timer. */
        val isWholeChapter: Boolean
            get() = reference.verseStart == null

        /** The recording that plays, or `null` while it loads. */
        val recording: BibleAudioChapterRecording?
            get() = (media as? Media.Ready)?.recording

        /** Whether the recording times its verses, so the verse controls show. */
        val showsVerseControls: Boolean
            get() = recording?.verses?.isNotEmpty() == true
    }
}

/** How much of the Lyrics controls shows. */
internal enum class Controls { Expanded, Collapsed }

/** Whether the listener wants to hear the chapter that is loading. */
internal enum class TransportIntent { Playing, Paused }

/** Whether the reader's chapter has audio that can open Lyrics. */
internal sealed interface Availability {
    /** The recordings are being looked up. */
    data object Checking : Availability

    /** No recording plays the chapter. */
    data object Unavailable : Availability

    /** [recording] plays the chapter, and [narrators] lists every recording found so far. */
    data class Playable(
        val recording: BibleAudioChapterRecording,
        val narrators: NarratorList,
    ) : Availability
}

/** The audio of the chapter Lyrics shows. */
internal sealed interface Media {
    /** The chapter's recordings for load [generation] are being looked up. */
    data class Loading(
        val generation: Long,
        val intent: TransportIntent,
    ) : Media

    /** [recording], found by load [generation], plays the chapter. */
    data class Ready(
        val generation: Long,
        val recording: BibleAudioChapterRecording,
    ) : Media
}

/** The recordings a listener can switch between. */
internal sealed interface NarratorList {
    /** The recordings found so far, the preferred one first. */
    val known: List<BibleAudioChapterRecording>

    /** More recordings may still be found. */
    data class Partial(
        override val known: List<BibleAudioChapterRecording>,
    ) : NarratorList

    /** Every recording has been found. */
    data class Settled(
        override val known: List<BibleAudioChapterRecording>,
    ) : NarratorList
}

/** The sleep timer. */
internal sealed interface Sleep {
    /** No timer is set. */
    data object Off : Sleep

    /**
     * Playback pauses at [deadlineElapsedRealtime], measured by `SystemClock.elapsedRealtime`.
     *
     * @property generation Which timer this is, so a timer that was replaced or turned off does nothing.
     * @property duration The length the listener chose.
     */
    data class Armed(
        val generation: Long,
        val duration: Duration,
        val deadlineElapsedRealtime: Long,
    ) : Sleep
}
