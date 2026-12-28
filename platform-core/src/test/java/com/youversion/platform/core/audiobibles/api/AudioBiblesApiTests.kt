package com.youversion.platform.core.audiobibles.api

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.api.YouVersionNetworkException
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleChapter
import com.youversion.platform.core.bibles.models.BibleVersionIndex
import com.youversion.platform.helpers.YouVersionPlatformTest
import com.youversion.platform.helpers.respondJson
import com.youversion.platform.helpers.startYouVersionPlatformTest
import com.youversion.platform.helpers.stopYouVersionPlatformTest
import com.youversion.platform.helpers.testInvalidResponse
import com.youversion.platform.helpers.testUnauthorizedNotPermitted
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioBiblesApiTests : YouVersionPlatformTest {
    private val recordingJson =
        """
        {"id":"opaque.recording","title":"Example Audio Bible","dramatized":true,"has_timings":true,
        "copyright":"Example Audio Credit","organization_id":"84069737-b409-40cc-95d5-c819edbe9a05",
        "bible_ids":[111,222],"language_tag":"en"}
        """.trimIndent()

    private val recording =
        AudioBible(
            id = "opaque.recording",
            title = "Example Audio Bible",
            isDramatized = true,
            hasTimings = true,
            copyright = "Example Audio Credit",
            organizationId = "84069737-b409-40cc-95d5-c819edbe9a05",
            versionIds = listOf(111, 222),
            languageTag = "en",
        )

    private fun recordingJson(
        id: String,
        stableIdField: String,
    ): String =
        """
        {"id":"$id",$stableIdField"title":"Example Audio Bible","dramatized":true,"has_timings":true,
        "bible_ids":[111],"language_tag":"en"}
        """.trimIndent()

    private val indexedChapterJson =
        """
        {"id":"3","passage_id":"JHN.3","title":"3",
        "verses":[{"id":"16","passage_id":"JHN.3.16","title":"16"}]}
        """.trimIndent()

    private val mp3Url = "https://media.example.test/audio/opaque%2Ffile.mp3?signature=a%2Bb"

    @AfterTest
    fun teardown() = stopYouVersionPlatformTest()

    private fun start(
        accessToken: String? = null,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): MockEngine {
        val engine = MockEngine(handler)
        startYouVersionPlatformTest(engine)
        YouVersionPlatformConfiguration.configure(appKey = "app", accessToken = accessToken)
        return engine
    }

    private fun HttpRequestData.query(): List<Pair<String, String>> =
        url.parameters.entries().flatMap { (name, values) -> values.map { name to it } }

    private fun chapterJson(timings: String): String =
        """
        {"id":"3","passage_id":"JHN.3","duration_ms":279300,
        "playback_sources":[{"url":"https://media.example.test/audio/manifest.m3u8","format":"hls"},
        {"url":"$mp3Url","format":"mp3"},
        {"url":"https://media.example.test/audio/future.ogg","format":"ogg"}],
        "timings":$timings}
        """.trimIndent()

    private fun expectedChapter(timings: List<AudioBibleTiming>?): AudioBibleChapter =
        AudioBibleChapter(
            id = "3",
            passageId = "JHN.3",
            durationMilliseconds = 279300,
            playbackSources =
                listOf(
                    AudioBiblePlaybackSource("https://media.example.test/audio/manifest.m3u8", "hls"),
                    AudioBiblePlaybackSource(mp3Url, "mp3"),
                    AudioBiblePlaybackSource("https://media.example.test/audio/future.ogg", "ogg"),
                ),
            timings = timings,
        )

    private suspend fun assertFailure(
        status: HttpStatusCode,
        reason: YouVersionNetworkException.Reason,
        block: suspend () -> Unit,
    ) {
        val exception = assertFailsWith<YouVersionNetworkException> { block() }
        assertEquals(reason, exception.reason)
        assertEquals(status.value, exception.statusCode)
    }

    @Test
    fun `test audio bibles sends the version filter and paging and decodes the page in server order`() =
        runTest {
            val pageToken = "next+opaque/=&?% fragment"
            start { request ->
                assertEquals("/v1/audio-bibles", request.url.encodedPath)
                assertEquals(
                    listOf("bible_id" to "111", "page_size" to "99", "page_token" to pageToken),
                    request.query(),
                )
                respondJson(
                    """
                    {"data":[$recordingJson,
                    {"id":"opaque.second","title":"Second recording","dramatized":false,"has_timings":false,
                    "copyright":null,"organization_id":null,"bible_ids":[111],"language_tag":"en"}],
                    "total_size":5,"next_page_token":"following+page/="}
                    """.trimIndent(),
                )
            }

            val page = YouVersionApi.audioBibles.audioBibles(versionId = 111, pageSize = 99, pageToken = pageToken)

            assertEquals(
                PaginatedResponse(
                    data =
                        listOf(
                            recording,
                            AudioBible(
                                id = "opaque.second",
                                title = "Second recording",
                                isDramatized = false,
                                hasTimings = false,
                                copyright = null,
                                organizationId = null,
                                versionIds = listOf(111),
                                languageTag = "en",
                            ),
                        ),
                    nextPageToken = "following+page/=",
                    totalSize = 5,
                ),
                page,
            )
        }

    @Test
    fun `test audio bibles keeps language ranges in order across pages and ends on no content`() =
        runTest {
            val languageRanges = listOf("es-MX", "en", "*")
            val engine =
                start { request ->
                    assertEquals("/v1/audio-bibles", request.url.encodedPath)
                    assertEquals(languageRanges, request.url.parameters.getAll("language_ranges[]"))
                    assertEquals("111", request.url.parameters["bible_id"])
                    when (request.url.parameters["page_token"]) {
                        null -> {
                            assertEquals("1", request.url.parameters["page_size"])
                            respondJson("""{"data":[$recordingJson],"next_page_token":"next+opaque/="}""")
                        }

                        else -> {
                            assertEquals("next+opaque/=", request.url.parameters["page_token"])
                            assertEquals("2", request.url.parameters["page_size"])
                            respond("", HttpStatusCode.NoContent)
                        }
                    }
                }

            val firstPage =
                YouVersionApi.audioBibles.audioBibles(versionId = 111, languageRanges = languageRanges, pageSize = 1)
            val nextPage =
                YouVersionApi.audioBibles.audioBibles(
                    versionId = 111,
                    languageRanges = languageRanges,
                    pageSize = 2,
                    pageToken = firstPage.nextPageToken,
                )

            assertEquals(PaginatedResponse(listOf(recording), nextPageToken = "next+opaque/="), firstPage)
            assertEquals(emptyList(), nextPage.data)
            assertNull(nextPage.nextPageToken)
            assertNull(nextPage.totalSize)
            assertEquals(2, engine.requestHistory.size)
        }

    @Test
    fun `test audio bibles without filters sends no query and returns an empty page for no content`() =
        runTest {
            start { request ->
                assertEquals("/v1/audio-bibles", request.url.encodedPathAndQuery)
                respond("", HttpStatusCode.NoContent)
            }

            assertEquals(PaginatedResponse(emptyList()), YouVersionApi.audioBibles.audioBibles())
        }

    @Test
    fun `test audio bibles rejects a page size outside one to ninety nine before sending`() =
        runTest {
            val engine = start { error("no request expected") }

            listOf(0, -1, 100).forEach { pageSize ->
                assertFailsWith<IllegalArgumentException> {
                    YouVersionApi.audioBibles.audioBibles(pageSize = pageSize)
                }
            }
            assertEquals(0, engine.requestHistory.size)
        }

    @Test
    fun `test audio bibles rejects a non positive version id and blank language ranges before sending`() =
        runTest {
            val engine = start { error("no request expected") }

            listOf(0, -1).forEach { versionId ->
                assertFailsWith<IllegalArgumentException> {
                    YouVersionApi.audioBibles.audioBibles(versionId = versionId)
                }
            }
            listOf(listOf(""), listOf(" "), listOf("en", "")).forEach { languageRanges ->
                assertFailsWith<IllegalArgumentException> {
                    YouVersionApi.audioBibles.audioBibles(languageRanges = languageRanges)
                }
            }
            assertEquals(0, engine.requestHistory.size)
        }

    @Test
    fun `test audio bibles sends a page token of dot or dot dot in the query`() =
        runTest {
            val pageTokens = mutableListOf<String?>()
            start { request ->
                assertEquals("/v1/audio-bibles", request.url.encodedPath)
                pageTokens += request.url.parameters["page_token"]
                respondJson("""{"data":[]}""")
            }

            YouVersionApi.audioBibles.audioBibles(pageToken = ".")
            YouVersionApi.audioBibles.audioBibles(pageToken = "..")

            assertEquals(listOf<String?>(".", ".."), pageTokens)
        }

    @Test
    fun `test audio bibles decodes omitted copyright and organization id as null`() =
        runTest {
            start {
                respondJson(
                    """
                    {"data":[{"id":"opaque.minimal","title":"Minimal recording","dramatized":false,
                    "has_timings":false,"bible_ids":[111],"language_tag":"en"}]}
                    """.trimIndent(),
                )
            }

            val page = YouVersionApi.audioBibles.audioBibles()

            assertEquals(
                PaginatedResponse(
                    data =
                        listOf(
                            AudioBible(
                                id = "opaque.minimal",
                                title = "Minimal recording",
                                isDramatized = false,
                                hasTimings = false,
                                copyright = null,
                                organizationId = null,
                                versionIds = listOf(111),
                                languageTag = "en",
                            ),
                        ),
                ),
                page,
            )
            assertNull(page.data.single().copyright)
            assertNull(page.data.single().organizationId)
        }

    @Test
    fun `test audio bibles decodes a present null and omitted stable id`() =
        runTest {
            start {
                respondJson(
                    """
                    {"data":[${recordingJson("first", stableIdField = """"stable_id":"stable+first/=",""")},
                    ${recordingJson("second", stableIdField = """"stable_id":null,""")},
                    ${recordingJson("third", stableIdField = "")}]}
                    """.trimIndent(),
                )
            }

            val page = YouVersionApi.audioBibles.audioBibles()

            assertEquals(
                listOf("first" to "stable+first/=", "second" to null, "third" to null),
                page.data.map { it.id to it.stableId },
            )
        }

    @Test
    fun `test audio bible decodes a present null and omitted stable id`() =
        runTest {
            val stableIdFields =
                mapOf(
                    "first" to """"stable_id":"stable+first/=",""",
                    "second" to """"stable_id":null,""",
                    "third" to "",
                )
            start { request ->
                val id = request.url.encodedPath.substringAfterLast("/")
                respondJson(recordingJson(id, stableIdField = stableIdFields.getValue(id)))
            }

            val recordings = stableIdFields.keys.map { YouVersionApi.audioBibles.audioBible(audioBibleId = it) }

            assertEquals(
                listOf("first" to "stable+first/=", "second" to null, "third" to null),
                recordings.map { it.id to it.stableId },
            )
        }

    @Test
    fun `test audio bibles sends each stable id unchanged and in order`() =
        runTest {
            val stableIds =
                listOf("b+c", "a&b", "a/b", "100%2F", "a=b", "a b", "a?b#c", "b+c", "", " ", ".", "..", "v9:é")
            start { request ->
                assertEquals("/v1/audio-bibles", request.url.encodedPath)
                assertEquals(stableIds.map { "stable_ids[]" to it }, request.query())
                assertEquals("", request.url.fragment)
                respondJson("""{"data":[$recordingJson]}""")
            }

            val page = YouVersionApi.audioBibles.audioBibles(stableIds = stableIds)

            assertEquals(PaginatedResponse(listOf(recording)), page)
        }

    @Test
    fun `test audio bibles percent encodes reserved characters in stable ids`() =
        runTest {
            start { request ->
                assertEquals(
                    listOf("a%2Bb", "a%26b", "a%2Fb", "a%25b", "a%3Db", "a+b", "a%3Fb"),
                    request.url.encodedQuery
                        .split("&")
                        .map { it.substringAfter("=") },
                )
                respondJson("""{"data":[]}""")
            }

            YouVersionApi.audioBibles.audioBibles(
                stableIds = listOf("a+b", "a&b", "a/b", "a%b", "a=b", "a b", "a?b"),
            )
        }

    @Test
    fun `test audio bibles with more than fifty stable ids leaves the limit to the server`() =
        runTest {
            val stableIds = List(51) { "stable.$it" }
            start { request ->
                assertEquals(stableIds, request.url.parameters.getAll("stable_ids[]"))
                respond("", HttpStatusCode.UnprocessableEntity)
            }

            assertFailure(HttpStatusCode.UnprocessableEntity, YouVersionNetworkException.Reason.REQUEST_REJECTED) {
                YouVersionApi.audioBibles.audioBibles(stableIds = stableIds)
            }
        }

    @Test
    fun `test audio bibles with empty stable ids sends only the other filters`() =
        runTest {
            val queries = mutableListOf<List<Pair<String, String>>>()
            start { request ->
                queries += request.query()
                respondJson("""{"data":[]}""")
            }

            YouVersionApi.audioBibles.audioBibles(stableIds = emptyList())
            YouVersionApi.audioBibles.audioBibles(stableIds = emptyList(), versionId = 111)

            assertEquals(listOf(emptyList(), listOf("bible_id" to "111")), queries)
        }

    @Test
    fun `test audio bibles without stable ids sends its arguments and no stable ids`() =
        runTest {
            start { request ->
                assertEquals(
                    listOf(
                        "bible_id" to "111",
                        "language_ranges[]" to "es-MX",
                        "language_ranges[]" to "en",
                        "page_size" to "20",
                        "page_token" to "next",
                    ),
                    request.query(),
                )
                respondJson("""{"data":[$recordingJson]}""")
            }

            val page = YouVersionApi.audioBibles.audioBibles(111, listOf("es-MX", "en"), 20, "next")

            assertEquals(PaginatedResponse(listOf(recording)), page)
        }

    @Test
    fun `test audio bibles keeps stable ids and other filters across pages and ends on no content`() =
        runTest {
            val stableIds = listOf("stable+b", "stable/a")
            val languageRanges = listOf("es-MX", "en")
            val engine =
                start { request ->
                    assertEquals("/v1/audio-bibles", request.url.encodedPath)
                    assertEquals(stableIds, request.url.parameters.getAll("stable_ids[]"))
                    assertEquals("111", request.url.parameters["bible_id"])
                    assertEquals(languageRanges, request.url.parameters.getAll("language_ranges[]"))
                    when (request.url.parameters["page_token"]) {
                        null -> {
                            assertEquals("1", request.url.parameters["page_size"])
                            respondJson("""{"data":[$recordingJson],"next_page_token":"next+opaque/="}""")
                        }

                        else -> {
                            assertEquals("next+opaque/=", request.url.parameters["page_token"])
                            assertEquals("2", request.url.parameters["page_size"])
                            respond("", HttpStatusCode.NoContent)
                        }
                    }
                }

            val firstPage =
                YouVersionApi.audioBibles.audioBibles(
                    stableIds = stableIds,
                    versionId = 111,
                    languageRanges = languageRanges,
                    pageSize = 1,
                )
            val nextPage =
                YouVersionApi.audioBibles.audioBibles(
                    stableIds = stableIds,
                    versionId = 111,
                    languageRanges = languageRanges,
                    pageSize = 2,
                    pageToken = firstPage.nextPageToken,
                )

            assertEquals(PaginatedResponse(listOf(recording), nextPageToken = "next+opaque/="), firstPage)
            assertEquals(PaginatedResponse(emptyList()), nextPage)
            assertEquals(2, engine.requestHistory.size)
        }

    @Test
    fun `test audio bibles filtered by stable ids returns an empty page for no content on the first page`() =
        runTest {
            val engine =
                start { request ->
                    assertEquals(listOf("stable_ids[]" to "stable.recording"), request.query())
                    respond("", HttpStatusCode.NoContent)
                }

            val page = YouVersionApi.audioBibles.audioBibles(stableIds = listOf("stable.recording"))

            assertEquals(PaginatedResponse(emptyList()), page)
            assertEquals(1, engine.requestHistory.size)
        }

    @Test
    fun `test audio bibles by default passes empty stable ids on without them and keeps the other arguments`() =
        runTest {
            val api = AudioBiblesApiWithoutStableIds(PaginatedResponse(listOf(recording), nextPageToken = "following"))

            val page =
                api.audioBibles(
                    versionId = 111,
                    languageRanges = listOf("es-MX", "en"),
                    pageSize = 20,
                    pageToken = "next",
                    stableIds = emptyList(),
                )

            assertEquals(PaginatedResponse(listOf(recording), nextPageToken = "following"), page)
            assertEquals(listOf(111, listOf("es-MX", "en"), 20, "next"), api.calls.single())
        }

    @Test
    fun `test audio bibles by default rejects stable ids instead of returning unfiltered recordings`() =
        runTest {
            val api = AudioBiblesApiWithoutStableIds(PaginatedResponse(listOf(recording)))

            assertFailsWith<UnsupportedOperationException> {
                api.audioBibles(stableIds = listOf("stable.recording"))
            }
            assertEquals(emptyList(), api.calls)
        }

    @Test
    fun `test audio bibles filtered by stable ids surfaces server validation failures`() =
        runTest {
            var status = HttpStatusCode.OK
            start { request ->
                assertEquals(listOf("stable_ids[]" to "malformed"), request.query())
                respondJson("""{"message":"Rejected"}""", status)
            }

            listOf(HttpStatusCode.BadRequest, HttpStatusCode.UnprocessableEntity).forEach { failure ->
                status = failure
                assertFailure(failure, YouVersionNetworkException.Reason.REQUEST_REJECTED) {
                    YouVersionApi.audioBibles.audioBibles(stableIds = listOf("malformed"))
                }
            }
        }

    @Test
    fun `test audio bibles filtered by stable ids rejects its other invalid arguments before sending`() =
        runTest {
            val engine = start { error("no request expected") }
            val stableIds = listOf("stable.recording")

            listOf<suspend () -> Unit>(
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, versionId = 0) },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, versionId = -1) },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, languageRanges = listOf("en", "")) },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, languageRanges = listOf(" ")) },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, pageSize = 0) },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, pageSize = 100) },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, pageToken = "") },
                { YouVersionApi.audioBibles.audioBibles(stableIds = stableIds, pageToken = " ") },
            ).forEach { assertFailsWith<IllegalArgumentException> { it() } }
            assertEquals(0, engine.requestHistory.size)
        }

    @Test
    fun `test audio bible sends an opaque id as one path segment`() =
        runTest {
            val ids = listOf("signed/id+.value%2F?param#fragment")
            val prefix = "/v1/audio-bibles/"
            val segments = mutableListOf<String>()
            start { request ->
                val path = request.url.encodedPath
                assertTrue(path.startsWith(prefix), path)
                segments += path.removePrefix(prefix)
                assertEquals(emptyList(), request.query())
                respondJson(recordingJson)
            }

            ids.forEach { assertEquals(recording, YouVersionApi.audioBibles.audioBible(audioBibleId = it)) }

            segments.forEach { assertFalse(it.contains("/"), it) }
            assertEquals(ids, segments.map { it.decodeURLPart() })
        }

    @Test
    fun `test index books book and chapters read the indexed text structure`() =
        runTest {
            val bookJson =
                """
                {"id":"JHN","title":"John","full_title":"The Gospel of John","abbreviation":"Jn",
                "canon":"new_testament","chapters":[$indexedChapterJson],
                "intro":{"id":"INTRO","passage_id":"JHN.INTRO","title":"Intro"}}
                """.trimIndent()
            val prefix = "/v1/audio-bibles/opaque%2Frecording"
            val engine =
                start { request ->
                    assertEquals(emptyList(), request.query())
                    when (request.url.encodedPath) {
                        "$prefix/index" -> respondJson("""{"text_direction":"ltr","books":[$bookJson]}""")
                        "$prefix/books" -> respondJson("""{"data":[$bookJson]}""")
                        "$prefix/books/JHN" -> respondJson(bookJson)
                        "$prefix/books/JHN/chapters" -> respondJson("""{"data":[$indexedChapterJson]}""")
                        else -> error("unexpected path ${request.url.encodedPath}")
                    }
                }

            val index = YouVersionApi.audioBibles.index(audioBibleId = "opaque/recording")
            val books = YouVersionApi.audioBibles.books(audioBibleId = "opaque/recording")
            val book = YouVersionApi.audioBibles.book(audioBibleId = "opaque/recording", bookId = "JHN")
            val chapters = YouVersionApi.audioBibles.chapters(audioBibleId = "opaque/recording", bookId = "JHN")

            assertEquals(4, engine.requestHistory.size)
            assertEquals("ltr", index.textDirection)
            assertEquals("JHN", index.books?.single()?.id)
            assertEquals("The Gospel of John", books.single().fullTitle)
            assertEquals("INTRO", book.intro?.id)
            assertEquals("JHN.3", book.chapters?.single()?.passageId)
            assertEquals(
                "JHN.3.16",
                chapters
                    .single()
                    .verses
                    ?.single()
                    ?.passageId,
            )
        }

    @Test
    fun `test chapter decodes sources exactly and millisecond timings`() =
        runTest {
            start { request ->
                assertEquals(
                    "/v1/audio-bibles/opaque.recording/books/JHN/chapters/3",
                    request.url.encodedPathAndQuery,
                )
                respondJson(
                    chapterJson(
                        """
                        [{"passage_id":"JHN.3.16+JHN.3.18","start_ms":287,"end_ms":6120},
                        {"passage_id":"JHN.3.19-20","start_ms":6120,"end_ms":11879}]
                        """.trimIndent(),
                    ),
                )
            }

            val chapter =
                YouVersionApi.audioBibles.chapter(audioBibleId = "opaque.recording", bookId = "JHN", chapterId = "3")

            assertEquals(
                expectedChapter(
                    listOf(
                        AudioBibleTiming(
                            passageId = "JHN.3.16+JHN.3.18",
                            startMilliseconds = 287,
                            endMilliseconds = 6120,
                        ),
                        AudioBibleTiming(passageId = "JHN.3.19-20", startMilliseconds = 6120, endMilliseconds = 11879),
                    ),
                ),
                chapter,
            )
            assertEquals(mp3Url, chapter?.playbackSources?.single { it.format == "mp3" }?.url)
        }

    @Test
    fun `test three dots and an encoded dot are sent as path segments`() =
        runTest {
            start { request ->
                assertEquals(
                    "/v1/audio-bibles/.../books/%252e/chapters/...",
                    request.url.encodedPathAndQuery,
                )
                respondJson(chapterJson("null"))
            }

            val chapter = YouVersionApi.audioBibles.chapter(audioBibleId = "...", bookId = "%2e", chapterId = "...")

            assertEquals(expectedChapter(null), chapter)
        }

    @Test
    fun `test books and chapters decode an empty list`() =
        runTest {
            start { respondJson("""{"data":[]}""") }

            assertEquals(emptyList(), YouVersionApi.audioBibles.books(audioBibleId = "opaque"))
            assertEquals(emptyList(), YouVersionApi.audioBibles.chapters(audioBibleId = "opaque", bookId = "JHN"))
        }

    @Test
    fun `test chapter decodes empty playback sources and empty timings`() =
        runTest {
            start {
                respondJson("""{"id":"3","passage_id":"JHN.3","duration_ms":0,"playback_sources":[],"timings":[]}""")
            }

            val chapter =
                YouVersionApi.audioBibles.chapter(audioBibleId = "opaque.recording", bookId = "JHN", chapterId = "3")

            assertEquals(
                AudioBibleChapter(
                    id = "3",
                    passageId = "JHN.3",
                    durationMilliseconds = 0,
                    playbackSources = emptyList(),
                    timings = emptyList(),
                ),
                chapter,
            )
        }

    @Test
    fun `test chapter decodes a timing that starts at zero`() =
        runTest {
            start { respondJson(chapterJson("""[{"passage_id":"JHN.3.1","start_ms":0,"end_ms":287}]""")) }

            val chapter =
                YouVersionApi.audioBibles.chapter(audioBibleId = "opaque.recording", bookId = "JHN", chapterId = "3")

            assertEquals(
                expectedChapter(
                    listOf(AudioBibleTiming(passageId = "JHN.3.1", startMilliseconds = 0, endMilliseconds = 287)),
                ),
                chapter,
            )
        }

    @Test
    fun `test chapter encodes reserved characters in recording book and chapter ids`() =
        runTest {
            val audioBibleId = "rec/1?a=b#c"
            val bookId = "JHN/2?x=y#z"
            val chapterId = "3/4?p=q#r"
            start { request ->
                assertEquals(
                    "/v1/audio-bibles/rec%2F1%3Fa=b%23c/books/JHN%2F2%3Fx=y%23z/chapters/3%2F4%3Fp=q%23r",
                    request.url.encodedPathAndQuery,
                )
                assertEquals(emptyList(), request.query())
                assertEquals("", request.url.fragment)
                respondJson(chapterJson("null"))
            }

            val chapter =
                YouVersionApi.audioBibles.chapter(
                    audioBibleId = audioBibleId,
                    bookId = bookId,
                    chapterId = chapterId,
                )

            assertEquals(expectedChapter(null), chapter)
        }

    @Test
    fun `test chapter with null timings has no timings`() =
        runTest {
            start { respondJson(chapterJson("null")) }

            val chapter =
                YouVersionApi.audioBibles.chapter(audioBibleId = "opaque.recording", bookId = "JHN", chapterId = "3")

            assertEquals(expectedChapter(null), chapter)
        }

    @Test
    fun `test chapter decodes omitted timings as null`() =
        runTest {
            start {
                respondJson(
                    """
                    {"id":"3","passage_id":"JHN.3","duration_ms":279300,
                    "playback_sources":[{"url":"https://media.example.test/audio/manifest.m3u8","format":"hls"},
                    {"url":"$mp3Url","format":"mp3"},
                    {"url":"https://media.example.test/audio/future.ogg","format":"ogg"}]}
                    """.trimIndent(),
                )
            }

            val chapter =
                YouVersionApi.audioBibles.chapter(audioBibleId = "opaque.recording", bookId = "JHN", chapterId = "3")

            assertEquals(expectedChapter(null), chapter)
            assertNull(chapter?.timings)
        }

    @Test
    fun `test chapter not found is null but index not found is rejected`() =
        runTest {
            start { respondJson("""{"message":"Not found"}""", HttpStatusCode.NotFound) }

            assertNull(YouVersionApi.audioBibles.chapter(audioBibleId = "absent", bookId = "JHN", chapterId = "3"))
            assertFailure(HttpStatusCode.NotFound, YouVersionNetworkException.Reason.REQUEST_REJECTED) {
                YouVersionApi.audioBibles.index(audioBibleId = "absent")
            }
        }

    @Test
    fun `test chapter failures other than not found propagate`() =
        runTest {
            val statuses =
                mapOf(
                    HttpStatusCode.NoContent to YouVersionNetworkException.Reason.REQUEST_FAILED,
                    HttpStatusCode.TooManyRequests to YouVersionNetworkException.Reason.RATE_LIMITED,
                    HttpStatusCode.InternalServerError to YouVersionNetworkException.Reason.SERVER_ERROR,
                    HttpStatusCode.Forbidden to YouVersionNetworkException.Reason.NOT_PERMITTED,
                    HttpStatusCode.BadRequest to YouVersionNetworkException.Reason.REQUEST_REJECTED,
                )
            var status = HttpStatusCode.OK
            start { respond("", status) }

            statuses.forEach { (failure, reason) ->
                status = failure
                assertFailure(failure, reason) {
                    YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = "JHN", chapterId = "3")
                }
            }
        }

    @Test
    fun `test every read under a recording fails on no content`() =
        runTest {
            start { respond("", HttpStatusCode.NoContent) }

            listOf<suspend () -> Unit>(
                { YouVersionApi.audioBibles.audioBible(audioBibleId = "opaque") },
                { YouVersionApi.audioBibles.index(audioBibleId = "opaque") },
                { YouVersionApi.audioBibles.books(audioBibleId = "opaque") },
                { YouVersionApi.audioBibles.book(audioBibleId = "opaque", bookId = "JHN") },
                { YouVersionApi.audioBibles.chapters(audioBibleId = "opaque", bookId = "JHN") },
                { YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = "JHN", chapterId = "3") },
            ).forEach { assertFailure(HttpStatusCode.NoContent, YouVersionNetworkException.Reason.REQUEST_FAILED, it) }
        }

    @Test
    fun `test dot and dot dot path segments fail before sending`() =
        runTest {
            val engine = start { error("no request expected") }

            listOf(".", "..").forEach { dotted ->
                listOf<suspend () -> Unit>(
                    { YouVersionApi.audioBibles.audioBible(audioBibleId = dotted) },
                    { YouVersionApi.audioBibles.index(audioBibleId = dotted) },
                    { YouVersionApi.audioBibles.books(audioBibleId = dotted) },
                    { YouVersionApi.audioBibles.book(audioBibleId = dotted, bookId = "JHN") },
                    { YouVersionApi.audioBibles.book(audioBibleId = "opaque", bookId = dotted) },
                    { YouVersionApi.audioBibles.chapters(audioBibleId = dotted, bookId = "JHN") },
                    { YouVersionApi.audioBibles.chapters(audioBibleId = "opaque", bookId = dotted) },
                    { YouVersionApi.audioBibles.chapter(audioBibleId = dotted, bookId = "JHN", chapterId = "3") },
                    { YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = dotted, chapterId = "3") },
                    { YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = "JHN", chapterId = dotted) },
                ).forEach { assertFailsWith<IllegalArgumentException> { it() } }
            }
            assertEquals(0, engine.requestHistory.size)
        }

    @Test
    fun `test blank ids and page tokens fail before sending`() =
        runTest {
            val engine = start { error("no request expected") }

            listOf("", " ").forEach { blank ->
                listOf<suspend () -> Unit>(
                    { YouVersionApi.audioBibles.audioBibles(pageToken = blank) },
                    { YouVersionApi.audioBibles.audioBible(audioBibleId = blank) },
                    { YouVersionApi.audioBibles.index(audioBibleId = blank) },
                    { YouVersionApi.audioBibles.books(audioBibleId = blank) },
                    { YouVersionApi.audioBibles.book(audioBibleId = blank, bookId = "JHN") },
                    { YouVersionApi.audioBibles.book(audioBibleId = "opaque", bookId = blank) },
                    { YouVersionApi.audioBibles.chapters(audioBibleId = blank, bookId = "JHN") },
                    { YouVersionApi.audioBibles.chapters(audioBibleId = "opaque", bookId = blank) },
                    { YouVersionApi.audioBibles.chapter(audioBibleId = blank, bookId = "JHN", chapterId = "3") },
                    { YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = blank, chapterId = "3") },
                    { YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = "JHN", chapterId = blank) },
                ).forEach { assertFailsWith<IllegalArgumentException> { it() } }
            }
            assertEquals(0, engine.requestHistory.size)
        }

    @Test
    fun `test a signed in request sends the access token and the app key`() =
        runTest {
            start(accessToken = "token") { request ->
                assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
                assertEquals("app", request.headers["x-yvp-app-key"])
                respondJson(recordingJson)
            }

            assertEquals(recording, YouVersionApi.audioBibles.audioBible(audioBibleId = "opaque.recording"))
        }

    @Test
    fun `test a signed out request sends the app key and no access token`() =
        runTest {
            start(accessToken = null) { request ->
                assertNull(request.headers[HttpHeaders.Authorization])
                assertEquals("app", request.headers["x-yvp-app-key"])
                respond("", HttpStatusCode.NoContent)
            }

            assertEquals(PaginatedResponse(emptyList()), YouVersionApi.audioBibles.audioBibles())
        }

    @Test
    fun `test audio bibles throws not permitted when unauthorized`() =
        testUnauthorizedNotPermitted { YouVersionApi.audioBibles.audioBibles() }

    @Test
    fun `test audio bibles throws invalid response on malformed body`() =
        testInvalidResponse { YouVersionApi.audioBibles.audioBibles() }

    @Test
    fun `test request logs redact the recording id and keep the rest of the path`() =
        runTest {
            val writer = CollectingLogWriter()
            val previousWriters = Logger.config.logWriterList
            Logger.setLogWriters(writer)
            val id = "signed/id+.value%2F"
            try {
                start { request ->
                    val path = request.url.encodedPath
                    when {
                        path == "/v1/audio-bibles" -> respondJson("""{"data":[]}""")
                        path.endsWith("/index") -> respondJson("""{"text_direction":"ltr","books":[]}""")
                        else -> respondJson(recordingJson)
                    }
                }
                YouVersionApi.audioBibles.audioBible(audioBibleId = id)
                YouVersionApi.audioBibles.index(audioBibleId = id)
                YouVersionApi.audioBibles.audioBibles(versionId = 111)
            } finally {
                Logger.setLogWriters(previousWriters)
            }

            val logged = writer.messages.joinToString("\n")
            assertTrue(logged.contains("/v1/audio-bibles/"), logged)
            assertTrue(logged.contains("%5Bredacted%5D/index"), logged)
            assertTrue(logged.contains("bible_id=111"), logged)
            assertFalse(logged.contains(id), logged)
            assertFalse(logged.contains("signed%2F"), logged)
        }

    @Test
    fun `test a short recording id stays in the version id query`() =
        runTest {
            val writer = CollectingLogWriter()
            val previousWriters = Logger.config.logWriterList
            Logger.setLogWriters(writer)
            try {
                start { request ->
                    when (request.url.encodedPath) {
                        "/v1/audio-bibles" -> respondJson("""{"data":[]}""")
                        else -> respondJson(recordingJson)
                    }
                }
                YouVersionApi.audioBibles.audioBible(audioBibleId = "111")
                YouVersionApi.audioBibles.audioBibles(versionId = 111)
            } finally {
                Logger.setLogWriters(previousWriters)
            }

            val logged = writer.messages.joinToString("\n")
            assertTrue(logged.contains("%5Bredacted%5D"), logged)
            assertTrue(logged.contains("bible_id=111"), logged)
            assertTrue(logged.contains("api.youversion.com"), logged)
        }

    @Test
    fun `test chapter throws invalid response on malformed body`() =
        testInvalidResponse {
            YouVersionApi.audioBibles.chapter(audioBibleId = "opaque", bookId = "JHN", chapterId = "3")
        }
}

private class CollectingLogWriter : LogWriter() {
    val messages = mutableListOf<String>()

    override fun log(
        severity: Severity,
        message: String,
        tag: String,
        throwable: Throwable?,
    ) {
        messages += message
    }
}

private class AudioBiblesApiWithoutStableIds(
    private val page: PaginatedResponse<AudioBible>,
) : AudioBiblesApi {
    val calls = mutableListOf<List<Any?>>()

    override suspend fun audioBibles(
        versionId: Int?,
        languageRanges: List<String>,
        pageSize: Int?,
        pageToken: String?,
    ): PaginatedResponse<AudioBible> {
        calls += listOf(versionId, languageRanges, pageSize, pageToken)
        return page
    }

    override suspend fun audioBible(audioBibleId: String): AudioBible = error("not expected")

    override suspend fun index(audioBibleId: String): BibleVersionIndex = error("not expected")

    override suspend fun books(audioBibleId: String): List<BibleBook> = error("not expected")

    override suspend fun book(
        audioBibleId: String,
        bookId: String,
    ): BibleBook = error("not expected")

    override suspend fun chapters(
        audioBibleId: String,
        bookId: String,
    ): List<BibleChapter> = error("not expected")

    override suspend fun chapter(
        audioBibleId: String,
        bookId: String,
        chapterId: String,
    ): AudioBibleChapter? = error("not expected")
}
