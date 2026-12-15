package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleReference
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BibleAudioSourceTests {
    private val api = mockk<AudioBiblesApi>()
    private val genesis1v1 = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1, verse = 1)

    private fun stubPage(
        pageToken: String?,
        vararg audioBibles: AudioBible,
        nextPageToken: String? = null,
        versionId: Int = 111,
    ) {
        coEvery { api.audioBibles(versionId = versionId, pageSize = 99, pageToken = pageToken) } returns
            audioBiblePage(*audioBibles, nextPageToken = nextPageToken)
    }

    private fun stubChapter(
        id: String,
        url: String,
        timings: List<AudioBibleTiming>? = listOf(AudioBibleTiming("GEN.1.1", 200, 3_250)),
    ) {
        coEvery { api.chapter(audioBibleId = id, bookId = "GEN", chapterId = "1") } returns audioChapter(url, timings)
    }

    @Test
    fun `skips missing, failing, untimed, insecure and inexact recordings across catalog pages`() =
        runTest {
            stubPage(
                null,
                audioBible("missing"),
                audioBible("failing"),
                audioBible("untimed", hasTimings = false),
                audioBible("insecure"),
                audioBible("combined"),
                audioBible("other-version", versionId = 999),
                nextPageToken = "page+2/=",
            )
            stubPage("page+2/=", audioBible("exact"))
            coEvery { api.chapter("missing", "GEN", "1") } returns null
            coEvery { api.chapter("failing", "GEN", "1") } throws IllegalStateException("500")
            stubChapter("insecure", "http://example.test/insecure.mp3")
            stubChapter(
                "combined",
                "https://example.test/combined.mp3",
                listOf(AudioBibleTiming("GEN.1.1-2", 200, 5_000)),
            )
            stubChapter("exact", "https://example.test/exact.mp3")

            val clip = BibleAudioSource.clip(genesis1v1, api)

            assertEquals(BibleAudioClip("https://example.test/exact.mp3", "mp3", 0, 3_250), clip)
            coVerify(exactly = 0) { api.chapter("untimed", any(), any()) }
            coVerify(exactly = 0) { api.chapter("other-version", any(), any()) }
        }

    @Test
    fun `a repeated catalog id keeps the first recording`() =
        runTest {
            stubPage(
                null,
                audioBible("dup", hasTimings = true, title = "First"),
                audioBible("dup", hasTimings = false, title = "Second"),
            )
            stubChapter("dup", "https://example.test/first.mp3")

            val clip =
                BibleAudioSource.clip(genesis1v1, api) { _, catalog ->
                    catalog
                }

            assertEquals("https://example.test/first.mp3", clip?.url)
        }

    @Test
    fun `a lowercase book id is requested in uppercase`() =
        runTest {
            stubPage(null, audioBible("exact"))
            stubChapter("exact", "https://example.test/exact.mp3")

            val clip =
                BibleAudioSource.clip(
                    BibleReference(versionId = 111, bookUSFM = "gen", chapter = 1, verse = 1),
                    api,
                )

            assertEquals(BibleAudioClip("https://example.test/exact.mp3", "mp3", 0, 3_250), clip)
            coVerify(exactly = 1) { api.chapter("exact", "GEN", "1") }
        }

    @Test
    fun `a whole chapter is never looked up`() =
        runTest {
            assertNull(BibleAudioSource.clip(BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1), api))

            coVerify(exactly = 0) { api.audioBibles(any(), any(), any(), any()) }
        }

    @Test
    fun `returns a playable clip before requesting a later catalog page`() =
        runTest {
            stubPage(null, audioBible("exact"), nextPageToken = "later")
            stubChapter("exact", "https://example.test/exact.mp3")

            val clip = BibleAudioSource.clip(genesis1v1, api)

            assertEquals("https://example.test/exact.mp3", clip?.url)
            coVerify(exactly = 0) { api.audioBibles(any(), any(), any(), pageToken = "later") }
        }

    @Test
    fun `no playable recording on any page has no clip`() =
        runTest {
            stubPage(null, audioBible("untimed", hasTimings = false))

            assertNull(BibleAudioSource.clip(genesis1v1, api))
        }

    @Test
    fun `a repeated page token stops the lookup`() =
        runTest {
            stubPage(null, nextPageToken = "loop")
            stubPage("loop", nextPageToken = "loop")

            assertFailsWith<IllegalStateException> { BibleAudioSource.clip(genesis1v1, api) }
        }

    @Test
    fun `cancellation while fetching a chapter is not treated as a missing recording`() =
        runTest {
            stubPage(null, audioBible("cancelled"), audioBible("exact"))
            coEvery { api.chapter("cancelled", "GEN", "1") } throws CancellationException("cancelled")
            stubChapter("exact", "https://example.test/exact.mp3")

            assertFailsWith<CancellationException> { BibleAudioSource.clip(genesis1v1, api) }
            coVerify(exactly = 0) { api.chapter("exact", any(), any()) }
        }

    @Test
    fun `a selection sees the whole catalog in server order and can prefer a later page`() =
        runTest {
            stubPage(null, audioBible("first"), audioBible("untimed", hasTimings = false), nextPageToken = "next")
            stubPage("next", audioBible("preferred"))
            stubChapter("first", "https://example.test/first.mp3")
            stubChapter("preferred", "https://example.test/preferred.mp3")
            val catalogs = mutableListOf<List<String>>()

            val clip =
                BibleAudioSource.clip(genesis1v1, api) { passage, audioBibles ->
                    assertEquals(genesis1v1, passage)
                    catalogs += audioBibles.map { it.id }
                    audioBibles.reversed()
                }

            assertEquals(listOf(listOf("first", "untimed", "preferred")), catalogs)
            assertEquals("https://example.test/preferred.mp3", clip?.url)
        }

    @Test
    fun `a selection that excludes every playable recording has no clip`() =
        runTest {
            stubPage(null, audioBible("first"), audioBible("untimed", hasTimings = false))
            stubChapter("first", "https://example.test/first.mp3")

            assertNull(
                BibleAudioSource.clip(genesis1v1, api) { _, audioBibles -> audioBibles.filter { !it.hasTimings } },
            )
            assertNull(BibleAudioSource.clip(genesis1v1, api) { _, _ -> emptyList() })
            coVerify(exactly = 0) { api.chapter("first", any(), any()) }
        }

    @Test
    fun `a selection falls back to the next recording it returned`() =
        runTest {
            stubPage(null, audioBible("unavailable"), audioBible("combined"), audioBible("exact"))
            coEvery { api.chapter("unavailable", "GEN", "1") } throws IllegalStateException("500")
            stubChapter(
                "combined",
                "https://example.test/combined.mp3",
                listOf(AudioBibleTiming("GEN.1.1-2", 200, 5_000)),
            )
            stubChapter("exact", "https://example.test/exact.mp3")

            val clip =
                BibleAudioSource.clip(genesis1v1, api) { _, audioBibles ->
                    audioBibles.filter { it.id != "exact" } + audioBibles.filter { it.id == "exact" }
                }

            assertEquals("https://example.test/exact.mp3", clip?.url)
        }

    @Test
    fun `a selection cannot add a recording from another listing`() =
        runTest {
            stubPage(null, audioBible("listed", hasTimings = false))
            stubChapter("stranger", "https://example.test/stranger.mp3")

            assertNull(BibleAudioSource.clip(genesis1v1, api) { _, _ -> listOf(audioBible("stranger")) })
            coVerify(exactly = 0) { api.chapter("stranger", any(), any()) }
        }

    @Test
    fun `a recording a selection repeats is tried once`() =
        runTest {
            val unplayable = audioBible("unplayable")
            stubPage(null, unplayable)
            coEvery { api.chapter("unplayable", "GEN", "1") } returns null

            assertNull(BibleAudioSource.clip(genesis1v1, api) { _, _ -> listOf(unplayable, unplayable) })
            coVerify(exactly = 1) { api.chapter("unplayable", any(), any()) }
        }

    @Test
    fun `a chapter for another passage or with no audio length is skipped`() =
        runTest {
            stubPage(null, audioBible("wrong-chapter"), audioBible("empty"))
            coEvery { api.chapter("wrong-chapter", "GEN", "1") } returns
                audioChapter("https://example.test/wrong.mp3", passageId = "GEN.2")
            coEvery { api.chapter("empty", "GEN", "1") } returns
                audioChapter("https://example.test/empty.mp3", durationMilliseconds = 0)

            assertNull(BibleAudioSource.clip(genesis1v1, api))
        }

    @Test
    fun `mp3 is preferred over hls, and hls plays when it is the only secure format`() =
        runTest {
            stubPage(null, audioBible("both"), audioBible("hls-only"))
            coEvery { api.chapter("both", "GEN", "1") } returns
                audioChapter(
                    url = "",
                    playbackSources =
                        listOf(
                            AudioBiblePlaybackSource("https://example.test/both.m3u8", "hls"),
                            AudioBiblePlaybackSource("https://example.test/both.mp3", "mp3"),
                        ),
                )
            coEvery { api.chapter("hls-only", "GEN", "1") } returns
                audioChapter(url = "https://example.test/only.m3u8", format = "hls")

            assertEquals(
                BibleAudioClip("https://example.test/both.mp3", "mp3", 0, 3_250),
                BibleAudioSource.clip(genesis1v1, api),
            )
            assertEquals(
                BibleAudioClip("https://example.test/only.m3u8", "hls", 0, 3_250),
                BibleAudioSource.clip(genesis1v1, api) { _, audioBibles -> audioBibles.drop(1) },
            )
        }

    @Test
    fun `unsupported formats and urls without a secure host are skipped`() =
        runTest {
            stubPage(null, audioBible("ogg"), audioBible("no-host"), audioBible("malformed"), audioBible("blank-host"))
            coEvery { api.chapter("ogg", "GEN", "1") } returns
                audioChapter("https://example.test/a.ogg", format = "ogg")
            stubChapter("no-host", "https:///chapter.mp3")
            stubChapter("malformed", "https://exa mple.test/chapter.mp3")
            stubChapter("blank-host", "HTTPS://%20/chapter.mp3")

            assertNull(BibleAudioSource.clip(genesis1v1, api))
        }

    @Test
    fun `an uppercase https scheme is secure`() =
        runTest {
            stubPage(null, audioBible("upper"))
            stubChapter("upper", "HTTPS://example.test/chapter.mp3")

            assertEquals("HTTPS://example.test/chapter.mp3", BibleAudioSource.clip(genesis1v1, api)?.url)
        }

    @Test
    fun `a timing may overrun the chapter by up to 50 milliseconds`() =
        runTest {
            val genesis1v2 = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1, verse = 2)
            stubPage(null, audioBible("exact"))
            stubChapter(
                "exact",
                "https://example.test/exact.mp3",
                listOf(AudioBibleTiming("GEN.1.1", 200, 3_000), AudioBibleTiming("GEN.1.2", 3_000, 6_050)),
            )

            assertEquals(
                BibleAudioClip("https://example.test/exact.mp3", "mp3", 3_000, 6_000),
                BibleAudioSource.clip(genesis1v2, api),
            )
        }

    @Test
    fun `a timing that overruns the chapter by more than 50 milliseconds is ignored`() =
        runTest {
            val genesis1v2 = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1, verse = 2)
            stubPage(null, audioBible("exact"))
            stubChapter(
                "exact",
                "https://example.test/exact.mp3",
                listOf(AudioBibleTiming("GEN.1.1", 200, 3_000), AudioBibleTiming("GEN.1.2", 3_000, 6_051)),
            )

            assertNull(BibleAudioSource.clip(genesis1v2, api))
        }

    @Test
    fun `timings that are missing, negative or empty give no clip`() =
        runTest {
            stubPage(null, audioBible("none"), audioBible("negative"), audioBible("empty"), audioBible("past-end"))
            stubChapter("none", "https://example.test/none.mp3", timings = null)
            stubChapter("negative", "https://example.test/negative.mp3", listOf(AudioBibleTiming("GEN.1.1", -1, 3_000)))
            stubChapter("empty", "https://example.test/empty.mp3", listOf(AudioBibleTiming("GEN.1.1", 3_000, 3_000)))
            stubChapter("past-end", "https://example.test/past.mp3", listOf(AudioBibleTiming("GEN.1.1", 6_000, 6_040)))

            assertNull(BibleAudioSource.clip(genesis1v1, api))
        }
}
