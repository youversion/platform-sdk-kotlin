package com.youversion.platform.core.audiobibles.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One Audio Bible recording in the catalog.
 *
 * @property id The recording's id. It is opaque and can change between catalog responses, so later Audio Bible
 *     requests must use the id from the response in hand.
 * @property stableId The durable key of the recording within this environment, or `null` when absent. Save it
 *     to compare recordings or to filter the catalog by it. Use the current [id], not this key, for playback and
 *     every other recording request.
 * @property title The display title.
 * @property isDramatized Whether the recording is dramatized.
 * @property hasTimings Whether the recording provides verse timings. It does not supply them; each
 *     [AudioBibleChapter.timings] holds the timings for that chapter.
 * @property copyright The recording's copyright notice, or `null` when it has none.
 * @property organizationId The id of the organization that publishes the recording, or `null` when it is not known.
 * @property versionIds The ids of the Bible versions whose text the recording reads.
 * @property languageTag The BCP 47 language tag of the recording.
 */
@Serializable
public class AudioBible
    @PlatformInternalApi
    constructor(
        @SerialName("id") public val id: String,
        @SerialName("stable_id") public val stableId: String? = null,
        @SerialName("title") public val title: String,
        @SerialName("dramatized") public val isDramatized: Boolean,
        @SerialName("has_timings") public val hasTimings: Boolean,
        @SerialName("copyright") public val copyright: String? = null,
        @SerialName("organization_id") public val organizationId: String? = null,
        @SerialName("bible_ids") public val versionIds: List<Int>,
        @SerialName("language_tag") public val languageTag: String,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is AudioBible) return false
            return id == other.id &&
                stableId == other.stableId &&
                title == other.title &&
                isDramatized == other.isDramatized &&
                hasTimings == other.hasTimings &&
                copyright == other.copyright &&
                organizationId == other.organizationId &&
                versionIds == other.versionIds &&
                languageTag == other.languageTag
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + stableId.hashCode()
            result = 31 * result + title.hashCode()
            result = 31 * result + isDramatized.hashCode()
            result = 31 * result + hasTimings.hashCode()
            result = 31 * result + copyright.hashCode()
            result = 31 * result + organizationId.hashCode()
            result = 31 * result + versionIds.hashCode()
            result = 31 * result + languageTag.hashCode()
            return result
        }

        override fun toString(): String =
            "AudioBible(id=$id, stableId=$stableId, title=$title, isDramatized=$isDramatized, " +
                "hasTimings=$hasTimings, copyright=$copyright, organizationId=$organizationId, " +
                "versionIds=$versionIds, languageTag=$languageTag)"
    }
