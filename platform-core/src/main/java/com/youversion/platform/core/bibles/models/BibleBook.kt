package com.youversion.platform.core.bibles.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A book of one Bible version, with its chapters and introduction when the platform sends them.
 *
 * @property id The book's USFM code, such as `GEN`, or `null` when the platform sends `null`.
 * @property title The book's name, such as `Genesis`, or `null` when the platform sends `null`.
 * @property fullTitle The book's long name, such as `The First Book of Moses, Commonly Called Genesis`, or `null` when
 *     the platform sends `null`.
 * @property abbreviation The book's abbreviated name, such as `Gen`, or `null` when the platform sends `null`.
 * @property canon The part of the Bible the book belongs to, such as `old_testament` or `new_testament`, or `null` when
 *     the platform sends `null`.
 * @property chapters The book's chapters, which can include entries without verses such as an introduction.
 *     `null` when the platform sends `null`.
 * @property intro The book's introduction, or `null` when the book has none or the platform does not send it.
 */
@Serializable
public class BibleBook
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.ID) public val id: String?,
        @SerialName(CodingKey.TITLE) public val title: String?,
        @SerialName(CodingKey.FULL_TITLE) public val fullTitle: String?,
        @SerialName(CodingKey.ABBREVIATION) public val abbreviation: String?,
        @SerialName(CodingKey.CANON) public val canon: String?,
        @SerialName(CodingKey.CHAPTERS) public val chapters: List<BibleChapter>?,
        @SerialName(CodingKey.INTRO) public val intro: BibleBookIntro? = null,
    ) {
        /** The book's USFM code, such as `GEN`. The same value as [id]. */
        public val usfm: String?
            get() = id

        /** Whether [canon] is `old_testament` or `new_testament`. */
        public val isCanonical: Boolean
            get() = canon == "old_testament" || canon == "new_testament"

        /** Whether the book has an [intro]. */
        public val hasIntro: Boolean
            get() = intro != null

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is BibleBook) return false
            return id == other.id &&
                title == other.title &&
                fullTitle == other.fullTitle &&
                abbreviation == other.abbreviation &&
                canon == other.canon &&
                chapters == other.chapters &&
                intro == other.intro
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + title.hashCode()
            result = 31 * result + fullTitle.hashCode()
            result = 31 * result + abbreviation.hashCode()
            result = 31 * result + canon.hashCode()
            result = 31 * result + chapters.hashCode()
            result = 31 * result + intro.hashCode()
            return result
        }

        override fun toString(): String =
            "BibleBook(id=$id, title=$title, fullTitle=$fullTitle, abbreviation=$abbreviation, canon=$canon, " +
                "chapters=$chapters, intro=$intro)"

        /** The JSON field names a [BibleBook] is read from and written to. */
        public object CodingKey {
            /** The field for [BibleBook.id]. */
            public const val ID: String = "id"

            /** The field for [BibleBook.title]. */
            public const val TITLE: String = "title"

            /** The field for [BibleBook.fullTitle]. */
            public const val FULL_TITLE: String = "full_title"

            /** The field for [BibleBook.abbreviation]. */
            public const val ABBREVIATION: String = "abbreviation"

            /** The field for [BibleBook.canon]. */
            public const val CANON: String = "canon"

            /** The field for [BibleBook.chapters]. */
            public const val CHAPTERS: String = "chapters"

            /** The field for [BibleBook.intro]. */
            public const val INTRO: String = "intro"
        }
    }
