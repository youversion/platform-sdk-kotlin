package com.youversion.platform.reader.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The sleep timer lengths a listener can choose, after Off. */
internal val sleepTimerOptions: List<Duration> =
    listOf(5.minutes, 10.minutes, 15.minutes, 30.minutes, 1.hours, 2.hours)

/** The chapter or book intro the reader is showing, with its loaded [version]. */
internal data class ReaderPassage(
    val reference: BibleReference?,
    val version: BibleVersion?,
)

/**
 * Connects Lyrics to the reader's current passage and lets Lyrics ask the reader to show another chapter.
 *
 * [openChapter] must cancel any superseded in-flight chapter request so only the latest requested chapter reaches
 * [passages], and must eventually cause [passages] to emit that destination.
 */
internal class ReaderPassageHost(
    val passages: Flow<ReaderPassage>,
    val openChapter: (BibleReference) -> Unit,
)

/** A narrator recording offered in the narrator picker. */
internal data class NarratorChoice(
    val id: String,
    val title: String,
    val isDramatized: Boolean,
    val isSelected: Boolean,
)

/** A sleep timer option in the sleep timer menu, where `null` [duration] means Off. */
internal data class SleepTimerChoice(
    val duration: Duration?,
    val isArmed: Boolean,
)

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

/** How the reader's Play button shows. */
internal enum class PlayButtonState { Hidden, Disabled, Enabled }

/** Whether the reader's chapter has audio that can open Lyrics. */
internal sealed interface Availability {
    /**
     * The recordings are being looked up.
     *
     * @property hasPreviousAudio Whether the passage before this one had audio, or, when its own lookup never finished,
     *     the last one before it whose answer was known.
     */
    data class Checking(
        val hasPreviousAudio: Boolean = false,
    ) : Availability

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

    /** Looking up the chapter's recordings failed; Play retries the lookup. */
    data object Failed : Media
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
