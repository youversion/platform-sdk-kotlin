package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleReference
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleAudioChapterLoaderTests {
    private val api = mockk<AudioBiblesApi>()
    private val genesis1 = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1)
    private val genesis1v1to2 =
        BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1, verseStart = 1, verseEnd = 2)

    private fun stubCatalog(
        vararg audioBibles: AudioBible,
        nextPageToken: String? = null,
        pageToken: String? = null,
    ) {
        coEvery { api.audioBibles(versionId = 111, pageSize = 99, pageToken = pageToken) } returns
            audioBiblePage(*audioBibles, nextPageToken = nextPageToken)
    }

    private fun stubChapter(
        id: String,
        timings: List<AudioBibleTiming>? =
            listOf(AudioBibleTiming("GEN.1.1", 200, 3_000), AudioBibleTiming("GEN.1.2", 3_000, 5_000)),
    ) {
        coEvery { api.chapter(audioBibleId = id, bookId = "GEN", chapterId = "1") } returns
            audioChapter("https://example.test/$id.mp3", timings)
    }

    private fun holdChapter(id: String): CompletableDeferred<AudioBibleChapter?> {
        val held = CompletableDeferred<AudioBibleChapter?>()
        coEvery { api.chapter(audioBibleId = id, bookId = "GEN", chapterId = "1") } coAnswers { held.await() }
        return held
    }

    private fun TestScope.loader(): BibleAudioChapterLoader =
        BibleAudioChapterLoader(api, StandardTestDispatcher(testScheduler))

    private fun List<BibleAudioChapterRecordings>.ids(): List<Pair<List<String>, Boolean>> =
        map { found -> found.recordings.map { it.id } to found.isSettled }

    @Test
    fun `the preferred recording is found while other chapter requests are held`() =
        runTest {
            stubCatalog(audioBible("a"), audioBible("b"), audioBible("c"))
            stubChapter("a")
            val heldB = holdChapter("b")
            val heldC = holdChapter("c")
            val emissions = mutableListOf<BibleAudioChapterRecordings>()
            val collector = launch { loader().recordings(genesis1, null, null).toList(emissions) }

            advanceUntilIdle()
            assertEquals(listOf(listOf("a") to false), emissions.ids())

            heldB.complete(audioChapter("https://example.test/b.mp3"))
            advanceUntilIdle()
            heldC.complete(null)
            advanceUntilIdle()
            collector.cancel()

            assertEquals(
                listOf(listOf("a") to false, listOf("a", "b") to false, listOf("a", "b") to true),
                emissions.ids(),
            )
        }

    @Test
    fun `a held recording earlier in the order decides which recording is preferred`() =
        runTest {
            stubCatalog(audioBible("a"), audioBible("b"))
            val heldA = holdChapter("a")
            stubChapter("b")
            val emissions = mutableListOf<BibleAudioChapterRecordings>()
            val collector = launch { loader().recordings(genesis1, null, null).toList(emissions) }

            advanceUntilIdle()
            assertTrue(emissions.isEmpty())

            heldA.complete(null)
            advanceUntilIdle()
            collector.cancel()

            assertEquals(listOf(listOf("b") to true), emissions.ids())
        }

    @Test
    fun `the retained narrator is tried first while it is still a candidate`() =
        runTest {
            stubCatalog(audioBible("a"), audioBible("b"))
            stubChapter("a")
            stubChapter("b")

            val emissions = loader().recordings(genesis1, null, preferredId = "b").toList()

            assertEquals(listOf("b", "a"), emissions.last().recordings.map { it.id })
            assertEquals("b", emissions.first().preferred?.id)
        }

    @Test
    fun `a retained narrator the new catalog does not list falls back to the first eligible recording`() =
        runTest {
            stubCatalog(audioBible("a"), audioBible("b"))
            coEvery { api.chapter("a", "GEN", "1") } returns null
            stubChapter("b")

            val emissions = loader().recordings(genesis1, null, preferredId = "old-id").toList()

            assertEquals(listOf(listOf("b") to true), emissions.ids())
        }

    @Test
    fun `a preferred stable id finds the recording under a changed id and keeps the others selectable`() =
        runTest {
            stubCatalog(
                audioBible("a", stableId = "stable-a"),
                audioBible("b-new", stableId = "stable-b"),
                audioBible("c"),
            )
            stubChapter("a")
            stubChapter("b-new")
            stubChapter("c")

            val emissions =
                loader().recordings(genesis1, null, preferredId = "b-old", preferredStableId = "stable-b").toList()

            assertEquals("b-new", emissions.first().preferred?.id)
            assertEquals(
                listOf("b-new" to "stable-b", "a" to "stable-a", "c" to null),
                emissions.last().recordings.map { it.id to it.stableId },
            )
        }

    @Test
    fun `a preferred stable id comes before a preferred id, which comes before the rest`() =
        runTest {
            stubCatalog(
                audioBible("a", stableId = "stable-a"),
                audioBible("b", stableId = "stable-b"),
                audioBible("c", stableId = "stable-c"),
            )
            stubChapter("a")
            stubChapter("b")
            stubChapter("c")

            val emissions =
                loader().recordings(genesis1, null, preferredId = "b", preferredStableId = "stable-c").toList()

            assertEquals(listOf("c", "b", "a"), emissions.last().recordings.map { it.id })
        }

    @Test
    fun `when preferred id is first it comes before preferred stable id, which comes before the rest`() =
        runTest {
            stubCatalog(
                audioBible("a", stableId = "stable-a"),
                audioBible("b", stableId = "stable-b"),
                audioBible("c", stableId = "stable-c"),
            )
            stubChapter("a")
            stubChapter("b")
            stubChapter("c")

            val emissions =
                loader()
                    .recordings(
                        genesis1,
                        null,
                        preferredId = "b",
                        preferredStableId = "stable-c",
                        isPreferredIdFirst = true,
                    ).toList()

            assertEquals(listOf("b", "c", "a"), emissions.last().recordings.map { it.id })
        }

    @Test
    fun `when preferred id is first and absent preferred stable id still comes before catalog order`() =
        runTest {
            stubCatalog(
                audioBible("a", stableId = "stable-a"),
                audioBible("b", stableId = "stable-b"),
                audioBible("c", stableId = "stable-c"),
            )
            stubChapter("a")
            stubChapter("b")
            stubChapter("c")

            val filtered =
                loader()
                    .recordings(
                        genesis1,
                        selection = { _, audioBibles -> audioBibles.filter { it.id != "b" } },
                        preferredId = "b",
                        preferredStableId = "stable-c",
                        isPreferredIdFirst = true,
                    ).toList()
            val gone =
                loader()
                    .recordings(
                        genesis1,
                        null,
                        preferredId = "gone",
                        preferredStableId = "stable-c",
                        isPreferredIdFirst = true,
                    ).toList()

            assertEquals(listOf("c", "a"), filtered.last().recordings.map { it.id })
            assertEquals(listOf("c", "a", "b"), gone.last().recordings.map { it.id })
        }

    @Test
    fun `a preferred stable id the selection leaves out falls back to the recordings it allows`() =
        runTest {
            stubCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"), audioBible("c"))
            stubChapter("a")
            stubChapter("b")
            stubChapter("c")

            val emissions =
                loader()
                    .recordings(
                        genesis1,
                        selection = { _, audioBibles -> listOf(audioBibles[2], audioBibles[1]) },
                        preferredId = null,
                        preferredStableId = "stable-a",
                    ).toList()

            assertEquals(listOf("c", "b"), emissions.last().recordings.map { it.id })
            coVerify(exactly = 0) { api.chapter("a", any(), any()) }
        }

    @Test
    fun `a preferred stable id the catalog does not list falls back to the preferred id, then catalog order`() =
        runTest {
            stubCatalog(audioBible("a", stableId = "stable-a"), audioBible("b"), audioBible("c"))
            stubChapter("a")
            stubChapter("b")
            stubChapter("c")

            val withPreferredId =
                loader().recordings(genesis1, null, preferredId = "c", preferredStableId = "stable-gone").toList()
            val withoutPreferredId =
                loader().recordings(genesis1, null, preferredId = null, preferredStableId = "stable-gone").toList()

            assertEquals(listOf("c", "a", "b"), withPreferredId.last().recordings.map { it.id })
            assertEquals(listOf("a", "b", "c"), withoutPreferredId.last().recordings.map { it.id })
        }

    @Test
    fun `null preferences keep the catalog order when recordings have no stable id`() =
        runTest {
            stubCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = null))
            stubChapter("a")
            stubChapter("b")

            val emissions = loader().recordings(genesis1, null, preferredId = null, preferredStableId = null).toList()

            assertEquals(listOf("a", "b"), emissions.last().recordings.map { it.id })
        }

    @Test
    fun `blank preferences keep the catalog order when recordings have the same blank ids`() =
        runTest {
            listOf("", " ").forEach { blank ->
                stubCatalog(
                    audioBible("a", stableId = "stable-a"),
                    audioBible("b", stableId = null),
                    audioBible("c", stableId = blank),
                    audioBible(blank),
                )
                coEvery { api.chapter(any(), "GEN", "1") } returns audioChapter("https://example.test/chapter.mp3")

                val stableIdEmissions =
                    loader().recordings(genesis1, null, preferredId = null, preferredStableId = blank).toList()
                val idEmissions =
                    loader().recordings(genesis1, null, preferredId = blank, preferredStableId = null).toList()

                assertEquals(listOf("a", "b", "c", blank), stableIdEmissions.last().recordings.map { it.id })
                assertEquals(listOf("a", "b", "c", blank), idEmissions.last().recordings.map { it.id })
            }
        }

    @Test
    fun `the selection sees the reference and the whole catalog in server order and orders the candidates`() =
        runTest {
            stubCatalog(audioBible("a"), audioBible("b"), nextPageToken = "next")
            stubCatalog(audioBible("c"), pageToken = "next")
            stubChapter("a")
            stubChapter("b")
            stubChapter("c")
            val seen = mutableListOf<Pair<BibleReference, List<String>>>()

            val emissions =
                loader()
                    .recordings(
                        genesis1,
                        selection = { reference, audioBibles ->
                            seen += reference to audioBibles.map { it.id }
                            listOf(audioBibles[2], audioBible("stranger"), audioBibles[0], audioBibles[2])
                        },
                        preferredId = null,
                    ).toList()

            assertEquals(listOf(genesis1 to listOf("a", "b", "c")), seen)
            assertEquals(listOf("c", "a"), emissions.last().recordings.map { it.id })
            coVerify(exactly = 0) { api.chapter("b", any(), any()) }
            coVerify(exactly = 0) { api.chapter("stranger", any(), any()) }
        }

    @Test
    fun `an empty selection plays nothing and requests no chapter`() =
        runTest {
            stubCatalog(audioBible("a"))
            stubChapter("a")

            val emissions =
                loader()
                    .recordings(
                        genesis1,
                        selection = { _, _ -> emptyList() },
                        preferredId = null,
                    ).toList()

            assertEquals(listOf(emptyList<String>() to true), emissions.ids())
            coVerify(exactly = 0) { api.chapter(any(), any(), any()) }
        }

    @Test
    fun `an untimed whole chapter plays from zero through its length with no verses`() =
        runTest {
            stubCatalog(audioBible("untimed", hasTimings = false))
            stubChapter("untimed", timings = null)

            val recording =
                loader()
                    .recordings(genesis1, null, null)
                    .toList()
                    .last()
                    .preferred!!

            assertEquals(0L, recording.startMilliseconds)
            assertEquals(6_000L, recording.endMilliseconds)
            assertTrue(recording.verses.isEmpty())
        }

    @Test
    fun `a passage plays only timed recordings whose timings cover it exactly`() =
        runTest {
            stubCatalog(audioBible("untimed", hasTimings = false), audioBible("partial"), audioBible("exact"))
            stubChapter("untimed")
            stubChapter("partial", timings = listOf(AudioBibleTiming("GEN.1.1", 200, 3_000)))
            stubChapter("exact")

            val found = loader().recordings(genesis1v1to2, null, null).toList().last()

            assertEquals(listOf("exact"), found.recordings.map { it.id })
            assertEquals(0L, found.preferred?.startMilliseconds)
            assertEquals(5_000L, found.preferred?.endMilliseconds)
            coVerify(exactly = 0) { api.chapter("untimed", any(), any()) }
        }

    @Test
    fun `a Listener's Bible chapter starts at zero and shows verse 1 before its late cue`() =
        runTest {
            stubCatalog(audioBible("niv-listeners", title = "NIV Listener's Bible"))
            coEvery { api.chapter("niv-listeners", "GEN", "1") } returns
                audioChapter(
                    "https://example.test/niv.mp3",
                    listOf(AudioBibleTiming("GEN.1.1", 4_640, 9_080), AudioBibleTiming("GEN.1.2", 9_080, 14_920)),
                    durationMilliseconds = 20_000,
                )

            val recording =
                loader()
                    .recordings(genesis1, null, null)
                    .toList()
                    .last()
                    .preferred!!

            assertEquals(0L, recording.startMilliseconds)
            assertEquals(4_640L, recording.verses.first().startMilliseconds)
            assertEquals(recording.verses.first(), recording.displayedVerse(0))
            assertEquals("NIV Listener's Bible", recording.title)
        }

    @Test
    fun `the catalog, the selection, and the chapter requests run on the coverage dispatcher`() =
        runTest {
            val executor = Executors.newSingleThreadExecutor { Thread(it, "coverage") }
            val threads = mutableListOf<String>()
            stubCatalog(audioBible("a"))
            coEvery { api.chapter("a", "GEN", "1") } coAnswers {
                threads += "chapter on ${Thread.currentThread().name.substringBefore(' ')}"
                audioChapter("https://example.test/a.mp3")
            }

            try {
                val emissions =
                    BibleAudioChapterLoader(api, executor.asCoroutineDispatcher())
                        .recordings(
                            genesis1,
                            selection = { _, audioBibles ->
                                threads += "selection on ${Thread.currentThread().name.substringBefore(' ')}"
                                audioBibles
                            },
                            preferredId = null,
                        ).toList()

                assertFalse(emissions.isEmpty())
                assertEquals(listOf("selection on coverage", "chapter on coverage"), threads)
            } finally {
                executor.shutdown()
            }
        }
}
