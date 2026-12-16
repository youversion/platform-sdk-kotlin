package com.youversion.platform.ui.views.rendering

import com.youversion.platform.core.bibles.data.BibleVersionMemoryCache
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BibleVersionRenderingVerseTextsTests {
    private val chapter = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1)

    private suspend fun repositoryWithHtml(html: String): BibleChapterRepository {
        val cache = BibleVersionMemoryCache()
        cache.addChapterContents(html, chapter)
        return BibleChapterRepository(
            memoryCache = cache,
            temporaryCache = BibleVersionMemoryCache(),
            persistentCache = BibleVersionMemoryCache(),
        )
    }

    @Test
    fun `verses that share a paragraph are split and a verse across paragraphs keeps both parts`() =
        runTest {
            val html =
                """
                <div>
                    <div class="s1">The Creation</div>
                    <div class="p">
                        <span class="yv-v" v="1"></span><span class="yv-vlbl">1</span>In the beginning.
                        <span class="yv-v" v="2"></span><span class="yv-vlbl">2</span>The earth was empty.
                    </div>
                    <div class="p">
                        <span class="yv-v" v="3"></span><span class="yv-vlbl">3</span>God said,
                    </div>
                    <div class="q1">Let there be light.</div>
                </div>
                """.trimIndent()

            val texts =
                BibleVersionRendering.verseTexts(
                    repositoryWithHtml(html),
                    BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1, verseStart = 2, verseEnd = 3),
                )

            assertEquals(
                mapOf(
                    1 to "In the beginning.",
                    2 to "The earth was empty.",
                    3 to "God said,\nLet there be light.",
                ),
                texts,
            )
        }

    @Test
    fun `a table's cells are read in row order`() =
        runTest {
            val html =
                """
                <div>
                    <table>
                        <tr>
                            <td><span class="yv-v" v="1"></span>Alpha</td>
                            <td>Beta</td>
                        </tr>
                        <tr>
                            <td><span class="yv-v" v="2"></span>Gamma</td>
                            <td>Delta</td>
                        </tr>
                    </table>
                </div>
                """.trimIndent()

            assertEquals(
                mapOf(1 to "Alpha\nBeta", 2 to "Gamma\nDelta"),
                BibleVersionRendering.verseTexts(repositoryWithHtml(html), chapter),
            )
        }

    @Test
    fun `a chapter with no text has no verse texts`() =
        runTest {
            assertNull(BibleVersionRendering.verseTexts(repositoryWithHtml("<div></div>"), chapter))
        }

    @Test
    fun `verseTexts splits text on the injected dispatcher`() =
        runTest {
            val threadsCreated = AtomicInteger(0)
            val executor =
                Executors.newSingleThreadExecutor { runnable ->
                    threadsCreated.incrementAndGet()
                    Thread(runnable, "verse-texts-test")
                }
            val html = """<div><div class="p"><span class="yv-v" v="1"></span>Hello</div></div>"""
            try {
                val texts =
                    BibleVersionRendering.verseTexts(
                        bibleChapterRepository = repositoryWithHtml(html),
                        reference = chapter,
                        dispatcher = executor.asCoroutineDispatcher(),
                    )
                assertEquals(mapOf(1 to "Hello"), texts)
                assertTrue(threadsCreated.get() >= 1)
            } finally {
                executor.shutdown()
            }
        }
}
