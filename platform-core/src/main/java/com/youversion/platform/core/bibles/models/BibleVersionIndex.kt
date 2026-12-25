package com.youversion.platform.core.bibles.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The layout of one Bible version: its text direction and its books with their chapters and verses, as
 * [com.youversion.platform.core.bibles.api.BiblesApi.versionIndex] fetches it.
 *
 * @property textDirection The version's text direction, such as `ltr` or `rtl`, or `null` when the platform sends
 *     `null`.
 * @property books The version's books, or `null` when the platform sends `null`.
 */
@Serializable
public class BibleVersionIndex
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.TEXT_DIRECTION) public val textDirection: String?,
        @SerialName(CodingKey.BOOKS) public val books: List<BibleBook>?,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is BibleVersionIndex) return false
            return textDirection == other.textDirection &&
                books == other.books
        }

        override fun hashCode(): Int {
            var result = textDirection.hashCode()
            result = 31 * result + books.hashCode()
            return result
        }

        override fun toString(): String = "BibleVersionIndex(textDirection=$textDirection, books=$books)"

        /** The JSON field names a [BibleVersionIndex] is read from and written to. */
        public object CodingKey {
            /** The field for [BibleVersionIndex.textDirection]. */
            public const val TEXT_DIRECTION: String = "text_direction"

            /** The field for [BibleVersionIndex.books]. */
            public const val BOOKS: String = "books"
        }
    }
