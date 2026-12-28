package com.youversion.platform.core.audiobibles.api

import com.youversion.platform.core.api.AUDIO_BIBLES_PATH
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.api.YouVersionNetworkException
import com.youversion.platform.core.api.buildYouVersionUrlString
import com.youversion.platform.core.api.languageRanges
import com.youversion.platform.core.api.pageSize
import com.youversion.platform.core.api.pageToken
import com.youversion.platform.core.api.parameter
import com.youversion.platform.core.api.parseApiBody
import com.youversion.platform.core.api.parseApiResponse
import com.youversion.platform.core.api.parsePaginatedResponse
import com.youversion.platform.core.api.requireValidPageSize
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleChapter
import com.youversion.platform.core.bibles.models.BibleVersionIndex
import com.youversion.platform.core.utilities.koin.PlatformCoreKoinComponent
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.appendPathSegments
import io.ktor.http.path

internal object AudioBiblesEndpoints : AudioBiblesApi {
    private val httpClient: HttpClient
        get() = PlatformCoreKoinComponent.httpClient

    override suspend fun audioBibles(
        versionId: Int?,
        languageRanges: List<String>,
        pageSize: Int?,
        pageToken: String?,
    ): PaginatedResponse<AudioBible> =
        audioBibles(
            versionId = versionId,
            languageRanges = languageRanges,
            pageSize = pageSize,
            pageToken = pageToken,
            stableIds = emptyList(),
        )

    override suspend fun audioBibles(
        versionId: Int?,
        languageRanges: List<String>,
        pageSize: Int?,
        pageToken: String?,
        stableIds: List<String>,
    ): PaginatedResponse<AudioBible> {
        versionId?.let { require(it > 0) { "versionId must be positive" } }
        require(languageRanges.all { it.isNotBlank() }) { "languageRanges must not contain blank values" }
        requireValidPageSize(pageSize)
        pageToken?.let { require(it.isNotBlank()) { "pageToken must not be blank" } }
        val url =
            buildYouVersionUrlString {
                path(AUDIO_BIBLES_PATH)
                stableIds.forEach { stableId -> parameters.append("stable_ids[]", stableId) }
                parameter("bible_id", versionId)
                languageRanges(languageRanges)
                pageSize(pageSize)
                pageToken(pageToken)
            }
        val response = httpClient.get(url)
        if (response.status == HttpStatusCode.NoContent) return PaginatedResponse(emptyList())
        return parsePaginatedResponse(response)
    }

    override suspend fun audioBible(audioBibleId: String): AudioBible = parseApiBody(resource(audioBibleId))

    override suspend fun index(audioBibleId: String): BibleVersionIndex = parseApiBody(resource(audioBibleId, "index"))

    override suspend fun books(audioBibleId: String): List<BibleBook> =
        parseApiResponse(resource(audioBibleId, "books"))

    override suspend fun book(
        audioBibleId: String,
        bookId: String,
    ): BibleBook {
        requireOpaqueSegment("bookId", bookId)
        return parseApiBody(resource(audioBibleId, "books", bookId))
    }

    override suspend fun chapters(
        audioBibleId: String,
        bookId: String,
    ): List<BibleChapter> {
        requireOpaqueSegment("bookId", bookId)
        return parseApiResponse(resource(audioBibleId, "books", bookId, "chapters"))
    }

    override suspend fun chapter(
        audioBibleId: String,
        bookId: String,
        chapterId: String,
    ): AudioBibleChapter? {
        requireOpaqueSegment("bookId", bookId)
        requireOpaqueSegment("chapterId", chapterId)
        val response = resource(audioBibleId, "books", bookId, "chapters", chapterId)
        if (response.status == HttpStatusCode.NotFound) return null
        return parseApiBody(response)
    }

    private suspend fun resource(
        audioBibleId: String,
        vararg segments: String,
    ): HttpResponse {
        requireOpaqueSegment("audioBibleId", audioBibleId)
        val url =
            buildYouVersionUrlString {
                path(AUDIO_BIBLES_PATH)
                appendPathSegments(listOf(audioBibleId, *segments), encodeSlash = true)
            }
        val response = httpClient.get(url)
        if (response.status == HttpStatusCode.NoContent) {
            throw YouVersionNetworkException.requestFailed(HttpStatusCode.NoContent)
        }
        return response
    }

    private fun requireOpaqueSegment(
        name: String,
        value: String,
    ) {
        require(value.isNotBlank() && value != "." && value != "..") {
            "$name must not be blank, \".\", or \"..\""
        }
    }
}
