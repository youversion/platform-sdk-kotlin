package com.youversion.platform.core.audiobibles.api

import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleChapter
import com.youversion.platform.core.bibles.models.BibleVersionIndex

/**
 * Reads the Audio Bible catalog, each recording's indexed text structure, and its playable chapters.
 *
 * A valid `YouVersionPlatformConfiguration.appKey` must be set. Which recordings are available depends on the app,
 * not the user, so every call works signed out.
 *
 * Every recording, book, and chapter id is opaque. Each is sent as given, as one path segment. An id of `.` or `..`
 * is rejected, because the HTTP client collapses that segment onto a different path even when it is
 * percent-encoded. Use the recording id from the response in hand, because it can change between catalog responses.
 */
public interface AudioBiblesApi {
    /**
     * Fetches one page of the Audio Bible recordings the app can access, in the server's order.
     *
     * The client does not remember filters. To continue with a [pageToken], send the same [versionId] and the same
     * [languageRanges] in the same order; [pageSize] may change. The server answers `400` when they differ. Follow
     * [PaginatedResponse.nextPageToken] until it is `null`. A response with no content is an empty last page.
     *
     * @param versionId Only recordings of this Bible version. `null` does not filter by version.
     * @param languageRanges BCP 47 language ranges in preference order, each sent as a `language_ranges[]` query
     *     value. The server returns recordings from the first range that matches any; `*` matches every language.
     *     Empty does not filter by language.
     * @param pageSize The number of recordings to return. When supplied, it must be between 1 and 99. `null` uses the
     *     platform default.
     * @param pageToken The [PaginatedResponse.nextPageToken] of the previous page.
     * @return The page of [AudioBible]s. [PaginatedResponse.totalSize] is the number across all pages, or `null`
     *     when the server omits it or for a response with no content.
     * @throws IllegalArgumentException if [versionId] is not positive, [languageRanges] contains a blank value,
     *     [pageSize] is outside the range stated above, or [pageToken] is blank.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun audioBibles(
        versionId: Int? = null,
        languageRanges: List<String> = emptyList(),
        pageSize: Int? = null,
        pageToken: String? = null,
    ): PaginatedResponse<AudioBible>

    /**
     * Fetches one page of the Audio Bible recordings that match any of the [stableIds], in the server's order.
     *
     * Use this to find saved recordings again. Use each result's current [AudioBible.id] for playback and every other
     * recording request.
     *
     * [stableIds] can be combined with [versionId] and [languageRanges]. The client does not remember filters. To
     * continue with a [pageToken], send the same [stableIds], the same [versionId], and the same [languageRanges] in
     * the same order; [pageSize] may change. The server answers `400` when they differ. Follow
     * [PaginatedResponse.nextPageToken] until it is `null`. A response with no content is an empty last page.
     *
     * The default implementation, kept for implementations written before this function existed, passes an empty
     * [stableIds] on to the [audioBibles] without it and throws [UnsupportedOperationException] for any other.
     *
     * @param versionId Only recordings of this Bible version. `null` does not filter by version.
     * @param languageRanges BCP 47 language ranges in preference order, each sent as a `language_ranges[]` query
     *     value. The server returns recordings from the first range that matches any; `*` matches every language.
     *     Empty does not filter by language.
     * @param pageSize The number of recordings to return. When supplied, it must be between 1 and 99. `null` uses the
     *     platform default.
     * @param pageToken The [PaginatedResponse.nextPageToken] of the previous page.
     * @param stableIds Up to 50 opaque [AudioBible.stableId] values, each sent unchanged as a `stable_ids[]` query
     *     value. Empty does not filter by stable id. The client does not check them; the server answers `422` for a
     *     malformed value or for more than 50.
     * @return The page of [AudioBible]s. [PaginatedResponse.totalSize] is the number across all pages, or `null`
     *     when the server omits it or for a response with no content.
     * @throws IllegalArgumentException if [versionId] is not positive, [languageRanges] contains a blank value,
     *     [pageSize] is outside the range stated above, or [pageToken] is blank.
     * @throws UnsupportedOperationException if [stableIds] is not empty and the implementation does not override this
     *     function.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun audioBibles(
        versionId: Int? = null,
        languageRanges: List<String> = emptyList(),
        pageSize: Int? = null,
        pageToken: String? = null,
        stableIds: List<String>,
    ): PaginatedResponse<AudioBible> {
        if (stableIds.isEmpty()) {
            return audioBibles(
                versionId = versionId,
                languageRanges = languageRanges,
                pageSize = pageSize,
                pageToken = pageToken,
            )
        }
        throw UnsupportedOperationException(
            "This AudioBiblesApi implementation does not support filtering by stableIds.",
        )
    }

    /**
     * Fetches one recording's metadata.
     *
     * @param audioBibleId The [AudioBible.id] from the response in hand.
     * @return The [AudioBible].
     * @throws IllegalArgumentException if [audioBibleId] is blank, `.`, or `..`.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response,
     *     including a response with no content.
     */
    public suspend fun audioBible(audioBibleId: String): AudioBible

    /**
     * Fetches a recording's books, chapters and verses.
     *
     * An indexed chapter may have no audio. [chapter] is authoritative for whether a chapter plays.
     *
     * @param audioBibleId The [AudioBible.id] from the response in hand.
     * @return The recording's [BibleVersionIndex].
     * @throws IllegalArgumentException if [audioBibleId] is blank, `.`, or `..`.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response,
     *     including a response with no content.
     */
    public suspend fun index(audioBibleId: String): BibleVersionIndex

    /**
     * Fetches a recording's books. A partly recorded book can list chapters that have no audio.
     *
     * @param audioBibleId The [AudioBible.id] from the response in hand.
     * @return The recording's [BibleBook]s.
     * @throws IllegalArgumentException if [audioBibleId] is blank, `.`, or `..`.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response,
     *     including a response with no content.
     */
    public suspend fun books(audioBibleId: String): List<BibleBook>

    /**
     * Fetches one of a recording's books. Its chapters can include chapters that have no audio.
     *
     * @param audioBibleId The [AudioBible.id] from the response in hand.
     * @param bookId The book's id, such as `JHN`.
     * @return The [BibleBook].
     * @throws IllegalArgumentException if [audioBibleId] or [bookId] is blank, `.`, or `..`.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response,
     *     including a response with no content.
     */
    public suspend fun book(
        audioBibleId: String,
        bookId: String,
    ): BibleBook

    /**
     * Fetches the indexed chapters of one of a recording's books. The list can include chapters that have no audio.
     *
     * @param audioBibleId The [AudioBible.id] from the response in hand.
     * @param bookId The book's id, such as `JHN`.
     * @return The book's [BibleChapter]s.
     * @throws IllegalArgumentException if [audioBibleId] or [bookId] is blank, `.`, or `..`.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response,
     *     including a response with no content.
     */
    public suspend fun chapters(
        audioBibleId: String,
        bookId: String,
    ): List<BibleChapter>

    /**
     * Fetches a chapter's audio and verse timings.
     *
     * This is authoritative for whether a chapter plays: an indexed chapter may have no audio.
     *
     * @param audioBibleId The [AudioBible.id] from the response in hand.
     * @param bookId The book's id, such as `JHN`.
     * @param chapterId The chapter's id within the book, such as `3`.
     * @return The [AudioBibleChapter], or `null` when the server answers `404` because the recording or chapter is
     *     not available to the app.
     * @throws IllegalArgumentException if [audioBibleId], [bookId] or [chapterId] is blank, `.`, or `..`.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any other invalid request or
     *     response, including a response with no content.
     */
    public suspend fun chapter(
        audioBibleId: String,
        bookId: String,
        chapterId: String,
    ): AudioBibleChapter?
}
