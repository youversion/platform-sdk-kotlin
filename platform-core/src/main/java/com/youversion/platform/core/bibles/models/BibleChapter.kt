package com.youversion.platform.core.bibles.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A chapter of a book in one Bible version, or an entry in the book's chapter list that has no verses, such as an
 * introduction.
 *
 * @property id The chapter's identifier within the book, such as `1`, or `null` when the platform sends `null`.
 * @property passageId The chapter's passage id, such as `GEN.1`, or `null` when the platform sends `null`.
 * @property title The chapter's label, such as `1` or `Introduction`, or `null` when the platform sends `null`.
 * @property verses The chapter's verses, or `null` when the platform sends `null`.
 */
@Serializable
public class BibleChapter
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.ID) public val id: String?,
        @SerialName(CodingKey.PASSAGE_ID) public val passageId: String?,
        @SerialName(CodingKey.TITLE) public val title: String?,
        @SerialName(CodingKey.VERSES) public val verses: List<BibleVerse>?,
    ) {
        /** Whether the chapter has at least one verse. `false` when [verses] is `null` or empty. */
        public val isCanonical: Boolean
            get() = verses?.isNotEmpty() == true

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is BibleChapter) return false
            return id == other.id &&
                passageId == other.passageId &&
                title == other.title &&
                verses == other.verses
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + passageId.hashCode()
            result = 31 * result + title.hashCode()
            result = 31 * result + verses.hashCode()
            return result
        }

        override fun toString(): String = "BibleChapter(id=$id, passageId=$passageId, title=$title, verses=$verses)"

        /** The JSON field names a [BibleChapter] is read from and written to. */
        public object CodingKey {
            /** The field for [BibleChapter.id]. */
            public const val ID: String = "id"

            /** The field for [BibleChapter.passageId]. */
            public const val PASSAGE_ID: String = "passage_id"

            /** The field for [BibleChapter.title]. */
            public const val TITLE: String = "title"

            /** The field for [BibleChapter.verses]. */
            public const val VERSES: String = "verses"
        }
    }
