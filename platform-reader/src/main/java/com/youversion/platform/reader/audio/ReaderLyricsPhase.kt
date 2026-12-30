package com.youversion.platform.reader.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The sleep timer lengths a listener can choose, after Off. */
internal val sleepTimerOptions: List<Duration> =
    listOf(5.minutes, 10.minutes, 15.minutes, 30.minutes, 1.hours, 2.hours)

/**
 * The chapter or book intro the reader is showing, with its loaded [version].
 *
 * @property isNavigationPending Whether the reader was asked to move and still shows the passage it is leaving, as
 *     while another version loads.
 * @property navigationCount How many times the reader landed on a passage it was asked for, as
 *     `BibleReaderViewModel.State.navigationCount`. A change with the same [reference] means the reader was asked for the
 *     passage it already showed.
 */
internal data class ReaderPassage(
    val reference: BibleReference?,
    val version: BibleVersion?,
    val isNavigationPending: Boolean = false,
    val navigationCount: Int = 0,
)

/**
 * Connects the audio session to the reader's current passage and lets it move the reader.
 *
 * [openChapter] must cancel any navigation still in flight, so only the latest destination reaches [passages]. Until
 * the reader shows that destination, [passages] must mark what it emits as [ReaderPassage.isNavigationPending]. A passage
 * without that mark is where the reader settled, which is another passage when a later navigation replaced this one.
 *
 * [onSeek] runs each time the listener moves playback within the chapter.
 */
internal class ReaderPassageHost(
    val passages: Flow<ReaderPassage>,
    val onSeek: () -> Unit = {},
    val openChapter: (BibleReference) -> Unit,
)

/**
 * The [ReaderPassageHost] of the reader [viewModel] runs. A seek clears the verse the reader is pointing at, such as a
 * search result, so the verse playback moves to is not dimmed.
 */
internal fun readerPassageHost(viewModel: BibleReaderViewModel): ReaderPassageHost =
    ReaderPassageHost(
        passages =
            viewModel.state.map {
                ReaderPassage(it.audioReference, it.bibleVersion, it.isNavigationPending, it.navigationCount)
            },
        onSeek = { viewModel.onAction(BibleReaderViewModel.Action.ClearFocusedReference) },
        openChapter = { viewModel.onAction(BibleReaderViewModel.Action.SelectReference(it)) },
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

/** Whether an audio session is open, as Lyrics or as the audio drawer, and what it is playing when it is. */
internal sealed interface ReaderLyricsPhase {
    /** No session is open, and [availability] says whether the reader's chapter can open one. */
    data class Idle(
        val availability: Availability,
    ) : ReaderLyricsPhase

    /**
     * A session is open on [reference].
     *
     * @property controls Whether the full controls show. For the drawer, whether the drawer itself shows.
     * @property nextChapter The chapter after [reference], or `null` at the end of the Bible.
     * @property previousChapter The chapter before [reference], or `null` at the start of the Bible.
     * @property presentation Whether the session shows as Lyrics or as the audio drawer.
     */
    data class Active(
        val reference: BibleReference,
        val controls: Controls,
        val media: Media,
        val narrators: NarratorList,
        val sleep: Sleep,
        val nextChapter: BibleReference?,
        val previousChapter: BibleReference?,
        val presentation: AudioPresentation = AudioPresentation.Lyrics,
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

/** Where an open session shows: over the reader as Lyrics, or below the chapter's text as the audio drawer. */
internal enum class AudioPresentation { Lyrics, Drawer }

/** How much of the audio controls shows. */
internal enum class Controls { Expanded, Collapsed }

/** Whether the listener wants to hear the chapter that is loading. */
internal enum class TransportIntent { Playing, Paused }

/** How the reader's Play button shows. */
internal enum class PlayButtonState { Hidden, Disabled, Enabled }

/** Whether the reader's chapter has audio that can open a session. */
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

/** The audio of the chapter an open session is on. */
internal sealed interface Media {
    /** The chapter's recordings for load [generation] are being looked up. */
    data class Loading(
        val generation: Long,
        val intent: TransportIntent,
    ) : Media

    /**
     * [recording], found by load [generation], plays the chapter.
     *
     * @property isAwaitingNavigation Whether [recording] played to its end while the reader was moving elsewhere, and
     *     the listener still expects audio once the reader settles.
     */
    data class Ready(
        val generation: Long,
        val recording: BibleAudioChapterRecording,
        val isAwaitingNavigation: Boolean = false,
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
