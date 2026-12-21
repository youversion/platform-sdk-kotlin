package com.youversion.platform.core.bibles.models

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A Bible version: a translation or edition of scripture, with its metadata and, when fetched with
 * [com.youversion.platform.core.bibles.api.BiblesApi.version], its books. Two versions are equal when their [id]s are
 * equal, whatever else differs.
 *
 * @property id The version's numeric id, which the rest of the SDK calls `versionId`.
 * @property abbreviation The version's abbreviation, such as `KJV`, or `null` when the platform sends none.
 * @property promotionalContent Text the publisher supplies about the version, such as a description or an
 *     acknowledgment, or `null` when the platform sends none.
 * @property copyright The version's copyright statement, or `null` when the platform sends none.
 * @property languageTag The language tag of the version's text, such as `en`, or `null` when the platform sends none.
 * @property localizedAbbreviation The version's localized abbreviation, which [displayTitle] and [shareUrl] prefer
 *     over [abbreviation], or `null` when the platform sends none.
 * @property localizedTitle The version's localized name, or `null` when the platform sends none.
 * @property readerFooter Information text about the version, read from the platform's `info` field, or `null` when
 *     the platform sends none.
 * @property readerFooterUrl The URL of the version publisher's website, or `null` when the platform sends none.
 * @property title The version's name, such as `King James Version`, or `null` when the platform sends none.
 * @property bookCodes The USFM codes of the books in the version, such as `GEN`, or `null` when the platform sends
 *     none.
 * @property books The version's books with their chapters and verses, from the version's index.
 *     [com.youversion.platform.core.bibles.api.BiblesApi.version] fills them in;
 *     [com.youversion.platform.core.bibles.api.BiblesApi.versions] and
 *     [com.youversion.platform.core.bibles.api.BiblesApi.versionMetaData] leave them `null`.
 * @property textDirection The version's text direction, such as `ltr` or `rtl`, or `null` when the platform sends
 *     none. [com.youversion.platform.core.bibles.api.BiblesApi.version] takes it from the version's index.
 * @property organizationId The id of the organization that publishes the version, which
 *     [com.youversion.platform.core.organizations.api.OrganizationsApi.organization] fetches, or `null` when the
 *     platform sends none.
 */
@Serializable
public class BibleVersion
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.ID) public val id: Int,
        @SerialName(CodingKey.ABBREVIATION) public val abbreviation: String? = null,
        @SerialName(CodingKey.PROMOTIONAL_CONTENT) public val promotionalContent: String? = null,
        @SerialName(CodingKey.COPYRIGHT) public val copyright: String? = null,
        @SerialName(CodingKey.LANGUAGE_TAG) public val languageTag: String? = null,
        @SerialName(CodingKey.LOCALIZED_ABBREVIATION) public val localizedAbbreviation: String? = null,
        @SerialName(CodingKey.LOCALIZED_TITLE) public val localizedTitle: String? = null,
        @SerialName(CodingKey.READER_FOOTER) public val readerFooter: String? = null,
        @SerialName(CodingKey.READER_FOOTER_URL) public val readerFooterUrl: String? = null,
        @SerialName(CodingKey.TITLE) public val title: String? = null,
        @SerialName(CodingKey.BOOK_CODES) public val bookCodes: List<String>? = null,
        @SerialName(CodingKey.BOOKS) public val books: List<BibleBook>? = null,
        @SerialName(CodingKey.TEXT_DIRECTION) public val textDirection: String? = null,
        @SerialName(CodingKey.ORGANIZATION_ID) public val organizationId: String? = null,
    ) {
        /** The JSON field names a [BibleVersion] is read from and written to. */
        public object CodingKey {
            /** The field for [BibleVersion.id]. */
            public const val ID: String = "id"

            /** The field for [BibleVersion.abbreviation]. */
            public const val ABBREVIATION: String = "abbreviation"

            /** The field for [BibleVersion.bookCodes]. */
            public const val BOOK_CODES: String = "books"

            // This will be merged from /index but we need to encode it for caching

            /** The field for [BibleVersion.books] when the SDK stores a version. The platform does not send it. */
            public const val BOOKS: String = "BibleBooks"

            /** The field for [BibleVersion.promotionalContent]. */
            public const val PROMOTIONAL_CONTENT: String = "promotional_content"

            /** The field for [BibleVersion.copyright]. */
            public const val COPYRIGHT: String = "copyright"

            /** The field for [BibleVersion.languageTag]. */
            public const val LANGUAGE_TAG: String = "language_tag"

            /** The field for [BibleVersion.localizedAbbreviation]. */
            public const val LOCALIZED_ABBREVIATION: String = "localized_abbreviation"

            /** The field for [BibleVersion.localizedTitle]. */
            public const val LOCALIZED_TITLE: String = "localized_title"

            /** The field for [BibleVersion.readerFooter]. */
            public const val READER_FOOTER: String = "info"

            /** The field for [BibleVersion.readerFooterUrl]. */
            public const val READER_FOOTER_URL: String = "publisher_url"

            /** The field for [BibleVersion.textDirection]. */
            public const val TEXT_DIRECTION: String = "text_direction"

            /** The field for [BibleVersion.title]. */
            public const val TITLE: String = "title"

            /** The field for [BibleVersion.organizationId]. */
            public const val ORGANIZATION_ID: String = "organization_id"
        }

        /** Whether [textDirection] is `rtl`. */
        public val isRightToLeft: Boolean
            get() = textDirection == "rtl"

        /** The USFM codes of [books], skipping books without one. Empty when [books] is `null`. */
        public val bookUSFMs: List<String>
            get() = books?.let { it.mapNotNull { book -> book.usfm } } ?: emptyList()

        /**
         * The book in [books] whose USFM code equals [usfm]. The match is case-sensitive.
         *
         * @return The book, or `null` when [books] is `null` or has no such book.
         */
        public fun book(usfm: String): BibleBook? = books?.find { it.usfm == usfm }

        /**
         * The name of the book whose USFM code equals [bookUsfm], as [book] finds it.
         *
         * @return The book's [BibleBook.title], or `null` when there is no such book or it has no title.
         */
        public fun bookName(bookUsfm: String): String? = book(bookUsfm)?.title

        /**
         * The attribution to show for this version: the first non-blank of [copyright] and [promotionalContent],
         * or null when both are blank. [copyright] comes first unless [shouldPreferPromotionalContent] is set,
         * as screens that show the full attribution text do.
         */
        @PlatformInternalApi
        public fun attribution(shouldPreferPromotionalContent: Boolean = false): String? {
            val candidates = listOf(copyright, promotionalContent)
            return (if (shouldPreferPromotionalContent) candidates.reversed() else candidates)
                .firstOrNull { !it.isNullOrBlank() }
        }

        /**
         * Parses a USFM passage id into a reference in this version, accepting the forms
         * [BibleReference.unvalidatedReference] accepts. [usfm] is trimmed and uppercased first. When it joins several
         * passage ids with `+`, such as `JHN.3.16+JHN.3.18`, each is parsed, those that fail are skipped, the rest are
         * merged with [BibleReference.referencesByMerging], and the first merged reference is returned. Checks that the
         * version has the book, but not the chapter or verses.
         *
         * @return The reference, or `null` when [usfm] cannot be parsed or [books] is `null` or has no such book.
         * @throws IllegalArgumentException if the chapter or a verse number is 0.
         */
        public fun reference(usfm: String): BibleReference? {
            val trimmedUSFM = usfm.trim().uppercase()
            if (trimmedUSFM.length < 3) {
                return null
            }

            // if there's a range indicated with + characters, return the first valid range:
            val subUSFMs = trimmedUSFM.split("+")
            if (subUSFMs.size > 1) {
                val refs = subUSFMs.mapNotNull { reference(it) }
                val merged = BibleReference.referencesByMerging(refs)
                return merged.firstOrNull()
            }

            val reference = BibleReference.unvalidatedReference(trimmedUSFM, id) ?: return null
            if (!isBookUSFMValid(reference.bookUSFM)) {
                return null
            }
            return reference
            // TODO: check that the chapter and verse numbers are valid for this version.
        }

        private fun isBookUSFMValid(usfm: String): Boolean {
            val books = books ?: return false
            val usfmUpper = usfm.uppercase()
            return books.any { it.usfm == usfmUpper }
        }

        /**
         * The titles of the chapters that have verses in the book whose USFM code equals [bookUsfm], as [book] finds
         * it, skipping chapters without a title.
         *
         * @return The titles, such as `1`, `2`, `3`. Empty when there is no such book or it has no chapters.
         */
        public fun chapterLabels(bookUsfm: String): List<String> =
            book(bookUsfm)
                ?.chapters
                ?.filter { it.isCanonical != false }
                ?.mapNotNull { it.title }
                ?: emptyList()

        /**
         * The chapters that have verses, as [BibleChapter.isCanonical] defines them, in the book whose USFM code
         * equals [bookUsfm], as [book] finds it.
         *
         * @return The chapters. Empty when there is no such book or it has no chapters.
         */
        public fun canonicalChapters(bookUsfm: String): List<BibleChapter> =
            book(bookUsfm)
                ?.chapters
                ?.filter { it.isCanonical == true }
                ?: emptyList()

        // Example: "https://www.bible.com/bible/111/1SA.3.10.NIV"

        /**
         * A bible.com link to [reference] in this version, such as `https://www.bible.com/bible/111/1SA.3.10.NIV`.
         * The link ends with [localizedAbbreviation], or [abbreviation] when that is `null` or empty, or [id] when both
         * are. It names only the chapter when [reference] is a whole chapter or ends on verse 999, which the platform
         * uses to mean the whole chapter. The link uses this version's [id], not [BibleReference.versionId].
         */
        public fun shareUrl(reference: BibleReference): String? {
            val prefix = "https://www.bible.com/bible/$id/"
            val book = reference.bookUSFM
            val version =
                localizedAbbreviation?.takeIf { it.isNotEmpty() }
                    ?: abbreviation?.takeIf { it.isNotEmpty() }
                    ?: id.toString()

            val verseStart = reference.verseStart
            val verseEnd = reference.verseEnd
            val chapterUrl = "$prefix$book.${reference.chapter}.$version"

            return when {
                verseEnd == WHOLE_CHAPTER_VERSE_END || verseStart == null -> {
                    chapterUrl
                }

                reference.isRange -> {
                    "$prefix$book.${reference.chapter}.$verseStart-$verseEnd.$version"
                }

                else -> {
                    "$prefix$book.${reference.chapter}.$verseStart.$version"
                }
            }
        }

        /**
         * Creates a display title for a Bible reference, optionally including the version abbreviation.
         *
         * @param reference The Bible reference to format
         * @param includesVersionAbbreviation Whether to append the version abbreviation (default: true)
         * @return A formatted display title (e.g., "John 3:16 KJV" or "يوحنا 16:3 KJV" for RTL)
         */
        public fun displayTitle(
            reference: BibleReference,
            includesVersionAbbreviation: Boolean = true,
        ): String {
            var referenceOnlyChunks = titleChunks(reference)
            if (isRightToLeft) {
                referenceOnlyChunks = referenceOnlyChunks.reversed()
            }
            val referenceOnlyTitle = referenceOnlyChunks.joinToString("")
            val titleChunks = mutableListOf(referenceOnlyTitle)

            if (includesVersionAbbreviation) {
                val abbreviation = localizedAbbreviation ?: abbreviation
                if (abbreviation != null) {
                    titleChunks.add(abbreviation)
                    if (isRightToLeft) {
                        titleChunks.reverse()
                    }
                }
            }

            return titleChunks.joinToString(" ")
        }

        /**
         * Generates title chunks for a Bible reference (e.g., ["John", " ", "3", ":", "16", "-", "17"]).
         * These chunks can be reversed for RTL languages and joined to form a display title.
         */
        private fun titleChunks(reference: BibleReference): List<String> {
            val bookUSFM = reference.bookUSFM
            val bookName = book(bookUSFM)?.title ?: ""

            val hasOneChapter = canonicalChapters(bookUSFM).count() == 1
            val chapterSeparator = if (hasOneChapter) " " else ":"
            val bookAndChapterSeparator = if (hasOneChapter) "" else " "
            val chapter = if (hasOneChapter) "" else reference.chapter.toString()

            val verseStart = reference.verseStart
            val verseEnd = reference.verseEnd

            return when {
                // Whole chapter, either as the platform marks it or with no verses specified
                verseEnd == WHOLE_CHAPTER_VERSE_END || verseStart == null -> {
                    listOf(bookName, bookAndChapterSeparator, chapter)
                }

                // Single verse (both start and end are the same)
                !reference.isRange -> {
                    listOf(bookName, bookAndChapterSeparator, chapter, chapterSeparator, verseStart.toString())
                }

                // Verse range (different start and end)
                else -> {
                    listOf(
                        bookName,
                        bookAndChapterSeparator,
                        chapter,
                        chapterSeparator,
                        verseStart.toString(),
                        "-",
                        verseEnd.toString(),
                    )
                }
            }
        }

        // ----- Equality
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is BibleVersion) return false
            return id == other.id
        }

        override fun hashCode(): Int = id.hashCode()

        override fun toString(): String =
            "BibleVersion(id=$id, abbreviation=$abbreviation, promotionalContent=$promotionalContent, " +
                "copyright=$copyright, languageTag=$languageTag, localizedAbbreviation=$localizedAbbreviation, " +
                "localizedTitle=$localizedTitle, readerFooter=$readerFooter, readerFooterUrl=$readerFooterUrl, " +
                "title=$title, bookCodes=$bookCodes, books=$books, textDirection=$textDirection, " +
                "organizationId=$organizationId)"

        // ----- Companion

        /** Sample values of [BibleVersion]. */
        public companion object {
            /** The end verse the platform uses to mean "the whole chapter" rather than a real verse number. */
            private const val WHOLE_CHAPTER_VERSE_END = 999

            /**
             * A sample King James Version with id 1 and no [BibleVersion.books], for previews. Each read returns a new
             * instance.
             */
            public val preview: BibleVersion
                get() {
                    val copyrightLong =
                        """
                        King James Version (KJV)

                        The King James Version (KJV) of the holy Bible was first printed in 1611, but the main edition used today is the 1769 version. The King James Version (KJV) is also known as the Authorized (or Authorised) Version (AV) because it was authorized to be read in churches. For over 300 years it was the main English translation used in the English speaking world, and is much admired and respected. About 400 words and phrases coined or popularised by the King James Version are part the English language today.
                        """.trimIndent()

                    return BibleVersion(
                        id = 1,
                        abbreviation = "KJV",
                        promotionalContent = copyrightLong,
                        copyright = null,
                        languageTag = "en",
                        localizedAbbreviation = "KJV",
                        localizedTitle = "King James Version",
                        readerFooter = "Text is from the King James Version",
                        readerFooterUrl = "https://www.biblesociety.org.uk",
                        title = "King James Version",
                        bookCodes = null,
                    )
                }
        }

        internal object Builder {
            fun merge(
                basic: BibleVersion,
                index: BibleVersionIndex,
            ): BibleVersion =
                BibleVersion(
                    id = basic.id,
                    abbreviation = basic.abbreviation,
                    promotionalContent = basic.promotionalContent,
                    copyright = basic.copyright,
                    languageTag = basic.languageTag,
                    localizedAbbreviation = basic.localizedAbbreviation,
                    localizedTitle = basic.localizedTitle,
                    readerFooter = basic.readerFooter,
                    readerFooterUrl = basic.readerFooterUrl,
                    title = basic.title,
                    bookCodes = basic.bookCodes,
                    books = index.books,
                    textDirection = index.textDirection,
                    organizationId = basic.organizationId,
                )
        }
    }
