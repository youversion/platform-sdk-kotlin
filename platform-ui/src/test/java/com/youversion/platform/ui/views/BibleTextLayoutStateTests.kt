package com.youversion.platform.ui.views

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BibleTextLayoutStateTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val versionRepository = mockk<BibleVersionRepository>()
    private lateinit var layoutState: BibleTextLayoutState
    private lateinit var listState: LazyListState
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
        coEvery { versionRepository.version(any()) } returns BibleVersion(id = 1, abbreviation = "KJV")
        PlatformKoinGraph.start(
            listOf(
                module {
                    single { versionRepository }
                    single { mockk<BibleChapterRepository>() }
                    single { BibleHighlightsRepository(api = mockk(relaxed = true)) }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
        unmockkObject(BibleVersionRendering)
    }

    private fun verse(number: Int) = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = number)

    private fun text(vararg verses: Pair<Int, String>): AnnotatedString =
        buildAnnotatedString {
            verses.forEach { (number, text) ->
                pushStringAnnotation(BibleReferenceAttribute.NAME, "1:GEN:1:$number")
                append(text)
                pop()
            }
        }

    private fun block(
        text: AnnotatedString = AnnotatedString(""),
        marginTop: Dp = 0.dp,
        rows: List<List<AnnotatedString>> = emptyList(),
    ): BibleTextBlock =
        BibleTextBlock(
            id = UUID.randomUUID(),
            text = text,
            chapter = 1,
            rows = rows,
            firstLineHeadIndent = 0,
            headIndent = 0,
            marginTop = marginTop,
            marginBottom = 0.dp,
            alignment = TextAlign.Start,
            footnotes = emptyList(),
        )

    /** Shows [blocks], or a chapter that failed to load when it is null, below a 50dp item of the host's own. */
    private fun setContent(
        blocks: List<BibleTextBlock>?,
        height: Dp = 1000.dp,
    ) {
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns blocks
        composeTestRule.setContent {
            val state =
                rememberBibleTextBlocksState(reference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1))
            layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            scope = rememberCoroutineScope()
            LazyColumn(state = listState, modifier = Modifier.width(300.dp).height(height)) {
                item { Spacer(Modifier.height(50.dp)) }
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun span(vararg numbers: Int): VerseVerticalSpan? =
        layoutState.verseVerticalSpanInViewport(listState, numbers.map(::verse), leadingItemCount = 1)

    private fun item(blockIndex: Int): LazyListItemInfo =
        listState.layoutInfo.visibleItemsInfo.single { it.index == blockIndex + 1 }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val node = composeTestRule.onNodeWithText(text).fetchSemanticsNode()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first()
    }

    private fun scrollBy(pixels: Float) {
        composeTestRule.runOnIdle { scope.launch { listState.scrollBy(pixels) } }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a one-line verse spans its line, below its block's margin and the host's own items`() {
        setContent(listOf(block(text(1 to "First")), block(text(2 to "a\n", 3 to "b\n", 4 to "c"), marginTop = 24.dp)))
        val layout = textLayout("a\nb\nc")
        val textTop = item(1).offset + with(composeTestRule.density) { 24.dp.toPx() }

        assertEquals(VerseVerticalSpan(textTop + layout.getLineTop(1), textTop + layout.getLineBottom(1)), span(3))
    }

    @Test
    fun `a verse on several lines spans from its first line to its last`() {
        setContent(listOf(block(text(1 to "a\n", 2 to "b\nc\nd\n", 3 to "e"))))
        val layout = textLayout("a\nb\nc\nd\ne")

        assertEquals(
            VerseVerticalSpan(item(0).offset + layout.getLineTop(1), item(0).offset + layout.getLineBottom(3)),
            span(2),
        )
    }

    @Test
    fun `a verse split over blocks spans all of them`() {
        setContent(
            listOf(
                block(text(1 to "a\n", 2 to "b")),
                block(text(2 to "c"), marginTop = 8.dp),
                block(text(2 to "d\n", 3 to "e"), marginTop = 8.dp),
            ),
        )
        val textTop = item(2).offset + with(composeTestRule.density) { 8.dp.toPx() }

        assertEquals(
            VerseVerticalSpan(
                top = item(0).offset + textLayout("a\nb").getLineTop(1),
                bottom = textTop + textLayout("d\ne").getLineBottom(0),
            ),
            span(2),
        )
    }

    @Test
    fun `a grouped cue spans from its first verse to its last`() {
        setContent(listOf(block(text(1 to "a\n", 2 to "b\n", 3 to "c\n", 4 to "d\n", 5 to "e"))))
        val layout = textLayout("a\nb\nc\nd\ne")

        assertEquals(
            VerseVerticalSpan(item(0).offset + layout.getLineTop(1), item(0).offset + layout.getLineBottom(3)),
            span(2, 4),
        )
    }

    @Test
    fun `a span moves with the list`() {
        setContent((1..60).map { block(text(it to "Verse $it")) }, height = 200.dp)
        val before = assertNotNull(span(3))

        scrollBy(20f)

        assertEquals(VerseVerticalSpan(before.top - 20f, before.bottom - 20f), span(3))
    }

    @Test
    fun `a verse with no block on screen, an unknown verse, and no verses at all have no span`() {
        setContent((1..60).map { block(text(it to "Verse $it")) }, height = 200.dp)

        assertNull(span(50))
        assertNull(span(99))
        assertNull(span())
    }

    @Test
    fun `a chapter that did not load has no spans`() {
        setContent(blocks = null)

        assertNull(span(1))
    }

    @Test
    fun `a verse in a table block spans the whole block`() {
        val rows = listOf(listOf(text(2 to "Selah")), listOf(text(3 to "Amen")))
        setContent(listOf(block(text(1 to "a")), block(rows = rows), block(text(4 to "b"))))
        val table = VerseVerticalSpan(item(1).offset.toFloat(), (item(1).offset + item(1).size).toFloat())

        assertEquals(table, span(3))
        assertNotEquals(table, span(4))
    }

    @Test
    fun `a table block between a cue's verses that holds none of them is not measured for it`() {
        val table = block(rows = listOf(listOf(text(2 to "Selah"))))
        val blocks = listOf(block(text(1 to "a")), table) + (3..60).map { block(text(it to "Verse $it")) }
        setContent(blocks, height = 60.dp)
        scrollBy(item(0).offset + item(0).size + 1f)
        assertTrue(
            listState.layoutInfo.visibleItemsInfo
                .first()
                .index == 2,
        )

        assertNull(span(1, 50))
    }

    @Test
    fun `a verse going on in blocks off screen reaches past the edge they are beyond`() {
        setContent((0 until 60).map { block(text(it / 30 + 1 to "Line $it")) }, height = 200.dp)
        val viewportBottom = listState.layoutInfo.viewportEndOffset

        val atStart = assertNotNull(span(1))
        assertEquals(item(0).offset.toFloat(), atStart.top)
        assertTrue(atStart.bottom > viewportBottom + 1f)

        composeTestRule.runOnIdle { scope.launch { listState.scrollToItem(11) } }
        composeTestRule.waitForIdle()
        assertEquals(0, item(10).offset)
        val inMiddle = assertNotNull(span(1))
        assertTrue(inMiddle.top < -1f)
        assertTrue(inMiddle.bottom > viewportBottom + 1f)

        scrollBy(100_000f)
        val atEnd = assertNotNull(span(2))
        assertTrue(atEnd.top < -1f)
        assertTrue(atEnd.bottom <= viewportBottom)
    }

    /** Thirty filler blocks, a paragraph with verses 1 to 40 on a line each, and thirty more filler blocks. */
    private fun setContentForReveal(target: BibleTextBlock = paragraph()) {
        val fillers = (1..30).map { block(AnnotatedString("Filler $it")) }
        setContent(fillers + target + fillers, height = 200.dp)
    }

    private fun paragraph(): BibleTextBlock =
        block(text(*(1..40).map { it to "Line $it\n" }.toTypedArray()), marginTop = 12.375.dp)

    private fun reveal(
        number: Int,
        isAnimated: Boolean,
        onFrame: () -> Unit = {},
    ): Boolean? {
        var isFound: Boolean? = null
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread {
            scope.launch {
                isFound = layoutState.revealVerse(listState, verse(number), leadingItemCount = 1, isAnimated)
            }
        }
        repeat(300) {
            composeTestRule.mainClock.advanceTimeByFrame()
            onFrame()
        }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        return isFound
    }

    private val position: Pair<Int, Int>
        get() = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset

    private fun assertAtTop(number: Int) {
        val top = assertNotNull(span(number)).top
        assertTrue(top > -1f && top <= 0f, "verse $number starts at $top")
    }

    @Test
    fun `an animated reveal scrolls through the text to a verse not yet composed and puts its line at the top`() {
        setContentForReveal()
        val positions = mutableSetOf<Pair<Int, Int>>()

        assertEquals(true, reveal(20, isAnimated = true) { positions += position })

        assertAtTop(20)
        assertTrue(positions.size > 5, "the list jumped: $positions")
    }

    @Test
    fun `an animated reveal back to the end of a paragraph does not run on to the paragraph's top first`() {
        setContentForReveal()
        scrollBy(100_000f)
        val offsetsInParagraph = mutableListOf<Int>()

        assertEquals(
            true,
            reveal(38, isAnimated = true) {
                if (listState.firstVisibleItemIndex == 31) {
                    offsetsInParagraph += listState.firstVisibleItemScrollOffset
                }
            },
        )

        assertAtTop(38)
        val lineHeight = assertNotNull(span(39)).height
        val overshoot = offsetsInParagraph.last() - offsetsInParagraph.min()
        assertTrue(overshoot < 5 * lineHeight, "went $overshoot past the verse")
    }

    @Test
    fun `an animated reveal of a verse already laid out animates straight to it`() {
        setContentForReveal()
        reveal(2, isAnimated = false)
        val offsets = mutableListOf<Int>()

        assertEquals(true, reveal(5, isAnimated = true) { offsets += listState.firstVisibleItemScrollOffset })

        assertAtTop(5)
        assertEquals(offsets.sorted(), offsets)
        assertTrue(offsets.distinct().size > 2, "the list jumped: $offsets")
    }

    @Test
    fun `an animated reveal of a verse in a table block puts the block at the top`() {
        setContentForReveal(block(rows = listOf(listOf(text(1 to "Selah")))))

        assertEquals(true, reveal(1, isAnimated = true))

        assertEquals(31 to 0, position)
    }

    @Test
    fun `a reveal without animation jumps to the verse`() {
        setContentForReveal()
        val positions = mutableSetOf<Pair<Int, Int>>()

        assertEquals(true, reveal(20, isAnimated = false) { positions += position })

        assertAtTop(20)
        assertEquals(1, positions.size, "the list animated: $positions")
    }

    @Test
    fun `interrupting an animated reveal does not scroll back to the target`() {
        setContentForReveal()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread {
            scope.launch {
                try {
                    layoutState.revealVerse(listState, verse(20), leadingItemCount = 1, isAnimated = true)
                } catch (_: CancellationException) {
                }
            }
        }
        repeat(8) { composeTestRule.mainClock.advanceTimeByFrame() }
        composeTestRule.runOnUiThread { scope.launch { listState.scrollToItem(0) } }
        repeat(8) { composeTestRule.mainClock.advanceTimeByFrame() }
        val interrupted = position
        repeat(300) { composeTestRule.mainClock.advanceTimeByFrame() }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(interrupted, position)
        assertTrue(position.first < 20, "the list returned to the target: $position")
    }

    @Test
    fun `revealing a verse the chapter has no block for reports it and leaves the list alone`() {
        setContentForReveal()

        assertEquals(false, reveal(99, isAnimated = true))
        assertEquals(false, reveal(99, isAnimated = false))

        assertEquals(0 to 0, position)
    }

    @Test
    fun `spans are equal when both ends are, and a span is never shorter than nothing`() {
        val span = VerseVerticalSpan(10f, 30f)

        assertEquals(20f, span.height)
        assertEquals(0f, VerseVerticalSpan(30f, 10f).height)
        assertEquals(VerseVerticalSpan(10f, 30f), span)
        assertEquals(VerseVerticalSpan(10f, 30f).hashCode(), span.hashCode())
        assertNotEquals(VerseVerticalSpan(11f, 30f), span)
        assertNotEquals(VerseVerticalSpan(10f, 31f), span)
        assertEquals("VerseVerticalSpan(top=10.0, bottom=30.0)", span.toString())
    }
}
