package com.youversion.platform.ui.views.audio

import androidx.compose.runtime.Immutable
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi

/**
 * A verse, or a group of verses read as one, that a [BibleAudioChapterRecording] times.
 *
 * @property references Each verse read, in verse order. A grouped cue such as `JHN.3.16+JHN.3.18` names both verses.
 * @property startMilliseconds Where the reading starts in the chapter audio.
 * @property endMilliseconds Where the reading ends in the chapter audio.
 */
@PlatformInternalApi
@Immutable
public class BibleAudioVerse internal constructor(
    public val references: List<BibleReference>,
    public val startMilliseconds: Long,
    public val endMilliseconds: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleAudioVerse) return false
        return references == other.references &&
            startMilliseconds == other.startMilliseconds &&
            endMilliseconds == other.endMilliseconds
    }

    override fun hashCode(): Int {
        var result = references.hashCode()
        result = 31 * result + startMilliseconds.hashCode()
        result = 31 * result + endMilliseconds.hashCode()
        return result
    }

    override fun toString(): String =
        "BibleAudioVerse(references=$references, startMilliseconds=$startMilliseconds, " +
            "endMilliseconds=$endMilliseconds)"
}

/**
 * One recording's audio for a whole chapter or a passage, ready to hand to a [BibleAudioTransport].
 *
 * Only [BibleAudioChapterLoader] builds one, from the recording's chapter audio and its verse timings.
 *
 * @property id The recording's id in the catalog listing it came from.
 * @property title The recording's display title.
 * @property isDramatized Whether the recording is dramatized.
 * @property copyright The recording's copyright notice, or `null` when it has none.
 * @property reference The whole chapter or passage the recording plays.
 * @property verses The timed verses in playback order, empty when the recording has no timings for the chapter.
 * @property stableId The recording's durable key, which stays the same when [id] changes, or `null` when the catalog
 *     gives none.
 */
@PlatformInternalApi
public class BibleAudioChapterRecording internal constructor(
    public val id: String,
    public val title: String,
    public val isDramatized: Boolean,
    public val copyright: String?,
    public val reference: BibleReference,
    internal val clip: BibleAudioClip,
    public val verses: List<BibleAudioVerse>,
    public val stableId: String? = null,
) {
    /** Where the recording's span starts in the chapter audio. A whole chapter starts at `0`. */
    public val startMilliseconds: Long
        get() = clip.startMilliseconds

    /** Where the recording's span ends in the chapter audio. */
    public val endMilliseconds: Long
        get() = clip.endMilliseconds

    /**
     * The verse to show at [positionMilliseconds], or `null` when the recording has no timings.
     *
     * A position in a gap between cues keeps the verse before it, and a position before the first cue, such as the
     * chapter's preamble at `0`, shows the first verse.
     */
    public fun displayedVerse(positionMilliseconds: Long): BibleAudioVerse? =
        verses.lastOrNull { it.startMilliseconds <= positionMilliseconds } ?: verses.firstOrNull()

    /**
     * The verse after [verse], or before it when [isNext] is `false`, or `null` at either end.
     *
     * A grouped verse is one step.
     */
    public fun adjacentVerse(
        verse: BibleAudioVerse,
        isNext: Boolean,
    ): BibleAudioVerse? {
        val index = verses.indexOf(verse)
        if (index < 0) return null
        return verses.getOrNull(if (isNext) index + 1 else index - 1)
    }

    /** The verse whose references include [reference], or `null` when the recording does not time it. */
    public fun verseContaining(reference: BibleReference): BibleAudioVerse? =
        verses.firstOrNull {
            reference in
                it.references
        }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleAudioChapterRecording) return false
        return id == other.id &&
            title == other.title &&
            isDramatized == other.isDramatized &&
            copyright == other.copyright &&
            reference == other.reference &&
            clip == other.clip &&
            verses == other.verses &&
            stableId == other.stableId
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + isDramatized.hashCode()
        result = 31 * result + copyright.hashCode()
        result = 31 * result + reference.hashCode()
        result = 31 * result + clip.hashCode()
        result = 31 * result + verses.hashCode()
        result = 31 * result + stableId.hashCode()
        return result
    }

    override fun toString(): String =
        "BibleAudioChapterRecording(id=$id, title=$title, isDramatized=$isDramatized, copyright=$copyright, " +
            "reference=$reference, clip=$clip, verses=$verses, stableId=$stableId)"
}
