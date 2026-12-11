package com.youversion.platform.core.audiobibles.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A chapter of an Audio Bible recording that has audio.
 *
 * @property id The chapter's id within its book.
 * @property passageId The chapter's passage id in USFM, such as `JHN.3`.
 * @property durationMilliseconds The length of the chapter's audio in milliseconds.
 * @property playbackSources The chapter's audio, one entry per format.
 * @property timings The verse timings in playback order, or `null` when the recording has no timings for this
 *     chapter.
 */
@Serializable
public class AudioBibleChapter
    @PlatformInternalApi
    constructor(
        @SerialName("id") public val id: String,
        @SerialName("passage_id") public val passageId: String,
        @SerialName("duration_ms") public val durationMilliseconds: Int,
        @SerialName("playback_sources") public val playbackSources: List<AudioBiblePlaybackSource>,
        @SerialName("timings") public val timings: List<AudioBibleTiming>? = null,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is AudioBibleChapter) return false
            return id == other.id &&
                passageId == other.passageId &&
                durationMilliseconds == other.durationMilliseconds &&
                playbackSources == other.playbackSources &&
                timings == other.timings
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + passageId.hashCode()
            result = 31 * result + durationMilliseconds
            result = 31 * result + playbackSources.hashCode()
            result = 31 * result + timings.hashCode()
            return result
        }

        override fun toString(): String =
            "AudioBibleChapter(id=$id, passageId=$passageId, durationMilliseconds=$durationMilliseconds, " +
                "playbackSources=$playbackSources, timings=$timings)"
    }

/**
 * One seekable audio file of an [AudioBibleChapter].
 *
 * @property url Where the audio is served, exactly as the platform issued it. Load it as given; playback does not add
 *     an app key.
 * @property format The audio's format as the platform names it, such as `hls`, `mp3` or `ogg`.
 */
@Serializable
public class AudioBiblePlaybackSource
    @PlatformInternalApi
    constructor(
        @SerialName("url") public val url: String,
        @SerialName("format") public val format: String,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is AudioBiblePlaybackSource) return false
            return url == other.url && format == other.format
        }

        override fun hashCode(): Int = 31 * url.hashCode() + format.hashCode()

        override fun toString(): String = "AudioBiblePlaybackSource(url=$url, format=$format)"
    }

/**
 * The span of an [AudioBibleChapter]'s audio that reads a verse or a group of verses.
 *
 * @property passageId The passage id of the verses read in this span in USFM, kept as the platform issued it. It
 *     can combine verses, as in `JHN.3.16+JHN.3.18`, or name a range, as in `JHN.3.19-20`.
 * @property startMilliseconds Where the span starts, in milliseconds from the start of the chapter. `0` is valid.
 * @property endMilliseconds The instant after the last included audio, in milliseconds from the start of the chapter.
 *     The next span can start at this same instant.
 */
@Serializable
public class AudioBibleTiming
    @PlatformInternalApi
    constructor(
        @SerialName("passage_id") public val passageId: String,
        @SerialName("start_ms") public val startMilliseconds: Int,
        @SerialName("end_ms") public val endMilliseconds: Int,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is AudioBibleTiming) return false
            return passageId == other.passageId &&
                startMilliseconds == other.startMilliseconds &&
                endMilliseconds == other.endMilliseconds
        }

        override fun hashCode(): Int {
            var result = passageId.hashCode()
            result = 31 * result + startMilliseconds
            result = 31 * result + endMilliseconds
            return result
        }

        override fun toString(): String =
            "AudioBibleTiming(passageId=$passageId, startMilliseconds=$startMilliseconds, " +
                "endMilliseconds=$endMilliseconds)"
    }
