package com.youversion.platform.core.bibles.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The introduction to a book of one Bible version. Fetch its text by passing [passageId] to
 * [com.youversion.platform.core.bibles.api.BiblesApi.passage].
 *
 * @property id The introduction's identifier within the book.
 * @property passageId The passage id of the introduction's text.
 * @property title The introduction's title, such as `Introduction to Genesis`.
 */
@Serializable
public class BibleBookIntro
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.ID) public val id: String,
        @SerialName(CodingKey.PASSAGE_ID) public val passageId: String,
        @SerialName(CodingKey.TITLE) public val title: String,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is BibleBookIntro) return false
            return id == other.id &&
                passageId == other.passageId &&
                title == other.title
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + passageId.hashCode()
            result = 31 * result + title.hashCode()
            return result
        }

        override fun toString(): String = "BibleBookIntro(id=$id, passageId=$passageId, title=$title)"

        /** The JSON field names a [BibleBookIntro] is read from and written to. */
        public object CodingKey {
            /** The field for [BibleBookIntro.id]. */
            public const val ID: String = "id"

            /** The field for [BibleBookIntro.passageId]. */
            public const val PASSAGE_ID: String = "passage_id"

            /** The field for [BibleBookIntro.title]. */
            public const val TITLE: String = "title"
        }
    }
