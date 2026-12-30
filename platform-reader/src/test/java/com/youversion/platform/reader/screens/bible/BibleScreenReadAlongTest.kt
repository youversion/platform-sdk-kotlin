package com.youversion.platform.reader.screens.bible

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleIntroRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.audio.READER_AUDIO_DRAWER_TAG
import com.youversion.platform.reader.audio.READ_ALONG_BAR_TAG
import com.youversion.platform.reader.audio.ReadAlongOverlay
import com.youversion.platform.reader.audio.ReaderLyricsFixture
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.audio.VERSION_ID
import com.youversion.platform.reader.audio.audioBible
import com.youversion.platform.reader.audio.genesis1
import com.youversion.platform.reader.audio.genesis2
import com.youversion.platform.reader.audio.readerPassageHost
import com.youversion.platform.reader.audio.testVersion
import com.youversion.platform.reader.components.turnOnReducedMotion
import com.youversion.platform.ui.views.BibleTextLayoutState
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.UUID
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each verse is read for one second, so playback at `n * 1_000L` is in verse `n + 1`. */
private const val VERSE_MILLIS = 1_000L

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp")
class BibleScreenReadAlongTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val restorationTester = StateRestorationTester(composeTestRule)

    private val versionRepository = mockk<BibleVersionRepository>(relaxed = true)

    private val readerState =
        MutableStateFlow(BibleReaderViewModel.State(bibleReference = genesis1, bibleVersion = testVersion))

    private val reader =
        mockk<BibleReaderViewModel>(relaxed = true) {
            every { state } returns readerState
            every { onAction(any()) } answers {
                val action = firstArg<BibleReaderViewModel.Action>()
                if (action is BibleReaderViewModel.Action.SelectReference) {
                    readerState.update { it.copy(bibleReference = action.reference) }
                }
                if (action is BibleReaderViewModel.Action.ScrollTargetReached) {
                    readerState.update { it.copy(scrollTargetReference = null) }
                }
                if (action is BibleReaderViewModel.Action.ClearFocusedReference) {
                    readerState.update { it.copy(focusedReference = null) }
                }
            }
        }

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
        PlatformKoinGraph.start(
            listOf(
                module {
                    single { versionRepository }
                    single { mockk<BibleChapterRepository>(relaxed = true) }
                    single { mockk<BibleIntroRepository>(relaxed = true) }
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

    private fun block(
        number: Int,
        text: String = "Verse text $number",
        headIndent: Int = 0,
        firstLineHeadIndent: Int = 0,
        chapter: BibleReference = genesis1,
    ): BibleTextBlock =
        BibleTextBlock(
            id = UUID.randomUUID(),
            rows = emptyList(),
            text =
                buildAnnotatedString {
                    pushStringAnnotation(
                        BibleReferenceAttribute.NAME,
                        "$VERSION_ID:${chapter.bookUSFM}:${chapter.chapter}:$number",
                    )
                    append(text)
                    pop()
                },
            chapter = chapter.chapter,
            firstLineHeadIndent = firstLineHeadIndent,
            headIndent = headIndent,
            marginTop = 8.dp,
            marginBottom = 0.dp,
            alignment = TextAlign.Start,
            footnotes = emptyList(),
        )

    private fun stubText(blocks: suspend (BibleReference) -> List<BibleTextBlock>) {
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers { blocks(arg(1)) }
    }

    private fun verseTimings(
        chapter: BibleReference,
        passageIds: List<String> = (1..60).map { "${chapter.chapterUSFM}.$it" },
    ): List<AudioBibleTiming> =
        passageIds.mapIndexed { index, passageId ->
            val start = index * VERSE_MILLIS.toInt()
            AudioBibleTiming(passageId, start, start + VERSE_MILLIS.toInt())
        }

    /** Presses Play on a chapter of sixty one-line verses, so the drawer opens on verse 1 with Read Along. */
    private fun readAlongTest(
        version: BibleVersion = testVersion,
        deviceDirection: LayoutDirection = LayoutDirection.Ltr,
        timings: List<AudioBibleTiming> = verseTimings(genesis1),
        blocks: suspend (BibleReference) -> List<BibleTextBlock> = { chapter ->
            (1..60).map { block(it, chapter = chapter) }
        },
        prepare: () -> Unit = {},
        beforePlay: () -> Unit = {},
        onScreenDisposed: (ReaderLyricsViewModel) -> Unit = {},
        block: suspend ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit,
    ) = runTest {
        coEvery { versionRepository.version(any()) } returns version
        stubText(blocks)
        val fixture = ReaderLyricsFixture(this)
        fixture.catalog(audioBible("a"))
        fixture.chapter("a", genesis1, timings, durationMilliseconds = 60 * VERSE_MILLIS.toInt())
        fixture.chapter("a", genesis2, verseTimings(genesis2), durationMilliseconds = 60 * VERSE_MILLIS.toInt())
        val lyrics =
            fixture.viewModel(
                passageHost = readerPassageHost(reader),
                audioMode = BibleReaderAudioMode.Drawer,
            )
        prepare()
        restorationTester.setContent {
            DisposableEffect(Unit) { onDispose { onScreenDisposed(lyrics) } }
            CompositionLocalProvider(LocalLayoutDirection provides deviceDirection) {
                BibleScreen(
                    viewModel = reader,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                    lyricsViewModel = lyrics,
                )
            }
        }
        fixture.sync()
        beforePlay()
        composeTestRule.onNodeWithContentDescription("Play").performClick()
        fixture.sync()
        assertTrue(lyrics.state.value.isDrawerExpanded)
        fixture.block(lyrics)
    }

    private fun ReaderLyricsFixture.sync() {
        repeat(3) {
            composeTestRule.waitForIdle()
            settle()
        }
        composeTestRule.waitForIdle()
    }

    private val bar: SemanticsNodeInteraction
        get() = composeTestRule.onNodeWithTag(READ_ALONG_BAR_TAG)

    private val list: SemanticsNodeInteraction
        get() = composeTestRule.onNode(hasScrollToIndexAction())

    private fun verse(number: Int): SemanticsNodeInteraction = composeTestRule.onNodeWithText("Verse text $number")

    private fun drawerControl(label: String): SemanticsNodeInteraction =
        composeTestRule.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag(READER_AUDIO_DRAWER_TAG)))

    private fun ReaderLyricsFixture.playTo(verse: Int) {
        transport.tick((verse - 1) * VERSE_MILLIS)
        sync()
    }

    /** Presses the drawer's arrow to verse [number], which its label names. */
    private fun ReaderLyricsFixture.stepToVerse(number: Int) {
        drawerControl("Verse $number").performClick()
        sync()
    }

    private fun swipeText(isUp: Boolean) {
        list.performTouchInput { if (isUp) swipeUp() else swipeDown() }
        composeTestRule.waitForIdle()
    }

    /** Drags the text by [byY] pixels and holds it still before letting go, so it does not fling. */
    private fun dragText(byY: Float) {
        list.performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, byY / 5), delayMillis = 100) }
            advanceEventTime(500)
            up()
        }
        composeTestRule.waitForIdle()
    }

    /** Scrolls the text down by [byY] pixels with the action an accessibility service uses, which is not a drag. */
    private fun scrollTextByAction(byY: Float) {
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, byY) }
        composeTestRule.waitForIdle()
    }

    private fun assertClose(
        expected: Dp,
        actual: Dp,
    ) = assertTrue(abs(expected.value - actual.value) <= 1f, "expected $expected but was $actual")

    /** The bar runs along the text block that holds verse [number] alone. */
    private fun assertBarBeside(number: Int) {
        val text = verse(number).getUnclippedBoundsInRoot()
        val bounds = bar.getUnclippedBoundsInRoot()
        assertClose(text.top, bounds.top)
        assertClose(text.bottom, bounds.bottom)
    }

    private fun assertAtTop(number: Int) {
        assertClose(list.getUnclippedBoundsInRoot().top, verse(number).getUnclippedBoundsInRoot().top)
    }

    /** The last verse whose whole block is in the list's viewport. */
    private fun lowestVisibleVerse(): Int {
        val visibleBottom = list.getUnclippedBoundsInRoot().bottom
        return (1..60).last { number ->
            composeTestRule.onAllNodes(hasText("Verse text $number")).fetchSemanticsNodes().isNotEmpty() &&
                verse(number).getUnclippedBoundsInRoot().bottom <= visibleBottom
        }
    }

    private val SemanticsNode.isScrolled: Boolean
        get() = config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f

    private fun lineCount(text: String): Int {
        val results = mutableListOf<TextLayoutResult>()
        val node = composeTestRule.onNodeWithText(text).fetchSemanticsNode()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().lineCount
    }

    private fun assertBarOnLeft(bounds: DpRect) {
        assertClose(16.dp, bounds.left - list.getUnclippedBoundsInRoot().left)
        assertClose(3.dp, bounds.width)
    }

    private fun assertBarOnRight(bounds: DpRect) {
        assertClose(16.dp, list.getUnclippedBoundsInRoot().right - bounds.right)
        assertClose(3.dp, bounds.width)
    }

    @Test
    fun `the bar marks the narrated verse in the left margin, 13dp before the text`() =
        readAlongTest {
            bar.assertIsDisplayed()
            assertBarBeside(1)
            assertBarOnLeft(bar.getUnclippedBoundsInRoot())
            assertClose(13.dp, verse(1).getUnclippedBoundsInRoot().left - bar.getUnclippedBoundsInRoot().right)
        }

    @Test
    fun `a left-to-right version keeps the bar on the left of a right-to-left device`() =
        readAlongTest(deviceDirection = LayoutDirection.Rtl) {
            assertBarBeside(1)
            assertBarOnLeft(bar.getUnclippedBoundsInRoot())
        }

    @Test
    fun `a right-to-left version puts the bar in the right margin of a left-to-right device`() =
        readAlongTest(
            version = BibleVersion(id = VERSION_ID, abbreviation = "NAV", textDirection = "rtl"),
        ) {
            assertBarBeside(1)
            assertBarOnRight(bar.getUnclippedBoundsInRoot())
        }

    @Test
    fun `indented paragraphs leave the bar where it is, and the bar leaves their wrapping alone`() {
        val long = "And God said, Let there be light, and there was light, and it was good. "
        val texts = (1..3).map { "$it $long$long" }
        val lineCounts = mutableListOf<Int>()
        val textBounds = mutableListOf<DpRect>()
        readAlongTest(
            blocks = {
                listOf(
                    block(1, texts[0]),
                    block(2, texts[1], headIndent = 4),
                    block(3, texts[2], firstLineHeadIndent = 1),
                )
            },
            beforePlay = {
                texts.forEach {
                    lineCounts += lineCount(it)
                    textBounds += composeTestRule.onNodeWithText(it).getUnclippedBoundsInRoot()
                }
            },
        ) {
            assertTrue(lineCounts.all { it > 1 }, "the paragraphs do not wrap: $lineCounts")
            val bars =
                (1..3).map {
                    playTo(it)
                    bar.getUnclippedBoundsInRoot()
                }

            assertEquals(1, bars.map { it.left to it.right }.distinct().size)
            assertBarOnLeft(bars.first())
            assertEquals(lineCounts, texts.map(::lineCount))
            assertEquals(
                textBounds.map { it.left to it.width },
                texts.map { text ->
                    composeTestRule.onNodeWithText(text).getUnclippedBoundsInRoot().let { it.left to it.width }
                },
            )
        }
    }

    @Test
    fun `the bar follows playback and verse steps, back to verse 1 as well`() =
        readAlongTest {
            playTo(2)
            assertBarBeside(2)

            stepToVerse(3)
            assertBarBeside(3)

            stepToVerse(2)
            stepToVerse(1)
            assertBarBeside(1)
        }

    @Test
    fun `a grouped cue is marked from its first verse to its last`() =
        readAlongTest(timings = verseTimings(genesis1, listOf("GEN.1.1", "GEN.1.2+GEN.1.4", "GEN.1.5"))) {
            playTo(2)

            assertClose(verse(2).getUnclippedBoundsInRoot().top, bar.getUnclippedBoundsInRoot().top)
            assertClose(verse(4).getUnclippedBoundsInRoot().bottom, bar.getUnclippedBoundsInRoot().bottom)
        }

    /** Steps from verse 1 to 2 and returns the bar's bounds on each of the next frames. */
    private fun ReaderLyricsFixture.framesOfMoveToVerse2(): List<DpRect> {
        composeTestRule.mainClock.autoAdvance = false
        transport.tick(VERSE_MILLIS)
        val frames =
            List(30) {
                composeTestRule.mainClock.advanceTimeByFrame()
                bar.getUnclippedBoundsInRoot()
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        return frames
    }

    @Test
    fun `the bar glides from one verse to the next`() =
        readAlongTest {
            val from = bar.getUnclippedBoundsInRoot().top
            val tops = framesOfMoveToVerse2().map { it.top }
            val to = bar.getUnclippedBoundsInRoot().top

            assertBarBeside(2)
            assertEquals(tops.sorted(), tops)
            assertTrue(tops.count { it > from + 1.dp && it < to - 1.dp } > 3, "the bar jumped: $tops")
        }

    @Test
    fun `with reduced motion the bar jumps to the next verse`() =
        readAlongTest(prepare = ::turnOnReducedMotion) {
            val from = bar.getUnclippedBoundsInRoot()
            val frames = framesOfMoveToVerse2()

            assertBarBeside(2)
            assertEquals(setOf(from, bar.getUnclippedBoundsInRoot()), frames.toSet() + from)
        }

    @Test
    fun `scrolling the text by hand carries the bar along with it, in every frame`() =
        readAlongTest {
            playTo(5)
            val before = bar.getUnclippedBoundsInRoot().top
            composeTestRule.mainClock.autoAdvance = false

            list.performTouchInput {
                down(center)
                repeat(8) {
                    moveBy(Offset(0f, -12f))
                    composeTestRule.mainClock.advanceTimeByFrame()
                }
            }
            repeat(3) {
                composeTestRule.mainClock.advanceTimeByFrame()
                assertBarBeside(5)
            }
            assertTrue(bar.getUnclippedBoundsInRoot().top < before)
            list.performTouchInput { up() }
            composeTestRule.mainClock.autoAdvance = true
        }

    @Test
    fun `the bar goes when the session ends and stays while the drawer is closed`() =
        readAlongTest { lyrics ->
            lyrics.onAction(ReaderLyricsViewModel.Action.Back)
            sync()
            bar.assertIsDisplayed()

            lyrics.onAction(ReaderLyricsViewModel.Action.Release)
            sync()
            bar.assertDoesNotExist()
        }

    @Test
    fun `verses in view are marked without scrolling`() =
        readAlongTest {
            val place = verse(1).getUnclippedBoundsInRoot()

            (2..4).forEach { playTo(it) }

            assertBarBeside(4)
            assertEquals(place, verse(1).getUnclippedBoundsInRoot())
        }

    @Test
    fun `narration reaching a verse below the visible text scrolls it to the top, clear of the drawer`() =
        readAlongTest {
            playTo(40)

            assertAtTop(40)
            assertBarBeside(40)
        }

    @Test
    fun `a verse the opening drawer covers is scrolled to the top`() =
        readAlongTest { lyrics ->
            lyrics.onAction(ReaderLyricsViewModel.Action.Back)
            sync()
            val lowest = lowestVisibleVerse()
            playTo(lowest)
            val place = verse(lowest).getUnclippedBoundsInRoot()
            assertTrue(place.top > list.getUnclippedBoundsInRoot().top + 100.dp, "the verse was scrolled to already")

            lyrics.onAction(ReaderLyricsViewModel.Action.ToggleControls)
            sync()

            assertTrue(list.getUnclippedBoundsInRoot().bottom < place.bottom, "the drawer covers nothing")
            assertAtTop(lowest)
        }

    @Test
    fun `stepping back to a verse above the visible text scrolls up to it`() =
        readAlongTest {
            playTo(40)
            verse(39).assertIsNotDisplayed()

            stepToVerse(39)

            assertAtTop(39)
            assertBarBeside(39)
        }

    @Test
    fun `scrolling away by hand stops following and leaves the drawer and playback alone, until a seek`() =
        readAlongTest { lyrics ->
            swipeText(isUp = true)
            verse(1).assertDoesNotExist()
            val place = list.getUnclippedBoundsInRoot()

            playTo(2)
            playTo(3)

            verse(3).assertDoesNotExist()
            assertTrue(lyrics.state.value.isDrawerExpanded)
            assertTrue(transport.isAudible)
            assertEquals(emptyList(), transport.seeks)
            assertEquals(place, list.getUnclippedBoundsInRoot())

            stepToVerse(4)
            assertAtTop(4)
        }

    @Test
    fun `scrolling back to the narrated verse by hand follows again`() =
        readAlongTest {
            swipeText(isUp = true)
            verse(1).assertDoesNotExist()
            repeat(3) { swipeText(isUp = false) }
            verse(1).assertIsDisplayed()

            playTo(40)

            assertAtTop(40)
        }

    @Test
    fun `with reduced motion the text jumps to the narrated verse`() =
        readAlongTest(prepare = ::turnOnReducedMotion) {
            composeTestRule.mainClock.autoAdvance = false
            transport.tick(39 * VERSE_MILLIS)
            repeat(4) { composeTestRule.mainClock.advanceTimeByFrame() }

            assertAtTop(40)
            composeTestRule.mainClock.autoAdvance = true
        }

    @Test
    fun `turning reduced motion on mid-session makes the next auto-scroll jump`() =
        readAlongTest {
            turnOnReducedMotion()
            composeTestRule.waitForIdle()

            composeTestRule.mainClock.autoAdvance = false
            transport.tick(39 * VERSE_MILLIS)
            repeat(4) { composeTestRule.mainClock.advanceTimeByFrame() }

            assertAtTop(40)
            composeTestRule.mainClock.autoAdvance = true
        }

    @Test
    fun `a verse narrated before the text arrives is scrolled to once it does`() {
        val held = CompletableDeferred<List<BibleTextBlock>>()
        readAlongTest(blocks = { held.await() }) {
            playTo(40)
            bar.assertIsNotDisplayed()

            held.complete((1..60).map { block(it) })
            sync()

            assertAtTop(40)
            assertBarBeside(40)
        }
    }

    @Test
    fun `a one-block chapter whose verse starts below the viewport is revealed once the chapter loads`() {
        val held = CompletableDeferred<List<BibleTextBlock>>()
        readAlongTest(
            blocks = { held.await() },
            beforePlay = {
                readerState.update { it.copy(fontSize = 400.sp) }
                composeTestRule.waitForIdle()
            },
        ) {
            verse(1).assertDoesNotExist()
            bar.assertIsNotDisplayed()

            held.complete(listOf(block(1)))
            sync()

            assertAtTop(1)
            assertBarBeside(1)
        }
    }

    @Test
    fun `a new session follows from its first verse although the reader had scrolled away in the last one`() =
        readAlongTest { lyrics ->
            swipeText(isUp = true)
            verse(1).assertDoesNotExist()
            lyrics.onAction(ReaderLyricsViewModel.Action.Release)
            sync()

            lyrics.onAction(ReaderLyricsViewModel.Action.Open)
            sync()

            assertAtTop(1)
        }

    @Test
    fun `a chapter step follows the new chapter although the reader had scrolled away in the last one`() =
        readAlongTest {
            swipeText(isUp = true)

            drawerControl("Next chapter").performClick()
            sync()
            assertBarBeside(1)
            playTo(40)

            assertAtTop(40)
        }

    @Test
    fun `Back while the verse action sheet covers the drawer does not collapse the drawer`() =
        readAlongTest { lyrics ->
            readerState.update { it.copy(selectedVerses = setOf(genesis1), showsVerseActionSheet = true) }
            sync()
            val dispatcher = composeTestRule.activity.onBackPressedDispatcher

            assertFalse(dispatcher.hasEnabledCallbacks())
            assertTrue(lyrics.state.value.isDrawerExpanded)

            readerState.update { it.copy(selectedVerses = emptySet(), showsVerseActionSheet = false) }
            sync()
            composeTestRule.runOnUiThread { dispatcher.onBackPressed() }
            sync()
            assertTrue(lyrics.state.value.isDrawerCollapsed)
        }

    @Test
    fun `a drag that starts on the bar scrolls the text`() =
        readAlongTest {
            val before = verse(8).getUnclippedBoundsInRoot().top

            bar.performTouchInput {
                down(center)
                repeat(5) { moveBy(Offset(0f, -20f), delayMillis = 100) }
                advanceEventTime(500)
                up()
            }
            composeTestRule.waitForIdle()

            assertTrue(verse(8).getUnclippedBoundsInRoot().top < before - 20.dp)
        }

    @Test
    fun `narration that moves on while the text is still scrolling to it is followed`() =
        readAlongTest {
            composeTestRule.mainClock.autoAdvance = false
            transport.tick(29 * VERSE_MILLIS)
            repeat(12) { if (!list.fetchSemanticsNode().isScrolled) composeTestRule.mainClock.advanceTimeByFrame() }
            assertTrue(list.fetchSemanticsNode().isScrolled)
            verse(30).assertDoesNotExist()
            transport.tick(49 * VERSE_MILLIS)
            composeTestRule.mainClock.autoAdvance = true
            composeTestRule.waitForIdle()

            assertAtTop(50)
        }

    @Test
    fun `a cue whose first verse the text leaves out is scrolled to by the verse it does have`() =
        readAlongTest(
            timings = verseTimings(genesis1, listOf("GEN.1.1", "GEN.1.39+GEN.1.40")),
            blocks = { ((1..60) - 39).map { block(it) } },
        ) {
            playTo(2)

            assertAtTop(40)
            assertBarBeside(40)
        }

    @Test
    fun `a search jump in the same chapter suspends Read Along until a seek`() =
        readAlongTest {
            playTo(1)
            readerState.update {
                it.copy(scrollTargetReference = BibleReference(VERSION_ID, "GEN", 1, 40))
            }
            sync()
            verse(40).assertIsDisplayed()
            val place = list.getUnclippedBoundsInRoot()

            playTo(2)

            verse(40).assertIsDisplayed()
            verse(2).assertDoesNotExist()
            assertEquals(place, list.getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
        }

    @Test
    fun `a same-chapter search jump suspends Read Along even while a reveal is pending`() =
        readAlongTest {
            playTo(1)
            verse(1).assertIsDisplayed()
            composeTestRule.mainClock.autoAdvance = false
            readerState.update {
                it.copy(
                    scrollTargetReference = BibleReference(VERSION_ID, "GEN", 1, 40),
                    focusedReference = BibleReference(VERSION_ID, "GEN", 1, 40),
                )
            }
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.mainClock.autoAdvance = true
            sync()

            verse(40).assertIsDisplayed()
            verse(1).assertDoesNotExist()
            val place = list.getUnclippedBoundsInRoot()

            playTo(2)

            verse(40).assertIsDisplayed()
            verse(2).assertDoesNotExist()
            assertEquals(place, list.getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
        }

    @Test
    fun `a cross-chapter search jump keeps the reader on the result while Drawer audio is active`() =
        readAlongTest {
            playTo(1)
            readerState.update {
                it.copy(
                    bibleReference = genesis2,
                    scrollTargetReference = BibleReference(VERSION_ID, "GEN", 2, 40),
                    focusedReference = BibleReference(VERSION_ID, "GEN", 2, 40),
                )
            }
            sync()

            verse(40).assertIsDisplayed()
            verse(1).assertDoesNotExist()
            val place = list.getUnclippedBoundsInRoot()

            playTo(2)

            verse(40).assertIsDisplayed()
            verse(2).assertDoesNotExist()
            assertEquals(place, list.getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
        }

    /**
     * Jumps to Genesis 2:40 as a search result does before its sheet closes, with no focused verse, and lets the text
     * land there while the chapter's audio is still loading. Returns the held audio lookup.
     */
    private fun ReaderLyricsFixture.landOnGenesis2Verse40BeforeAudio(): CompletableDeferred<AudioBibleChapter?> {
        val heldAudio = holdChapter("a", genesis2)
        readerState.update { it.copy(scrollTargetReference = BibleReference(VERSION_ID, "GEN", 2, 40)) }
        sync()
        readerState.update { it.copy(bibleReference = genesis2) }
        sync()

        verse(40).assertIsDisplayed()
        bar.assertDoesNotExist()
        assertNull(readerState.value.scrollTargetReference)
        assertNull(readerState.value.focusedReference)
        return heldAudio
    }

    private fun ReaderLyricsFixture.genesis2Audio(): AudioBibleChapter =
        audioChapter("a", genesis2, verseTimings(genesis2), durationMilliseconds = 60 * VERSE_MILLIS.toInt())

    @Test
    fun `a cross-chapter search jump that lands before the audio stays on the result until a seek`() =
        readAlongTest { lyrics ->
            val heldAudio = landOnGenesis2Verse40BeforeAudio()
            val place = verse(40).getUnclippedBoundsInRoot()

            heldAudio.complete(genesis2Audio())
            sync()

            assertEquals(
                listOf(BibleReference(VERSION_ID, "GEN", 2, 1)),
                lyrics.state.value
                    .readAlongVerse(genesis2)
                    ?.references,
            )
            assertEquals(place, verse(40).getUnclippedBoundsInRoot())
            verse(1).assertDoesNotExist()

            playTo(2)
            assertEquals(place, verse(40).getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
            playTo(30)
            assertAtTop(30)
        }

    @Test
    fun `a cross-chapter search result focused before the audio arrives stays put and stays focused`() =
        readAlongTest { lyrics ->
            val heldAudio = landOnGenesis2Verse40BeforeAudio()
            val result = BibleReference(VERSION_ID, "GEN", 2, 40)
            readerState.update { it.copy(focusedReference = result) }
            val place = verse(40).getUnclippedBoundsInRoot()

            heldAudio.complete(genesis2Audio())
            sync()
            playTo(2)

            assertTrue(lyrics.state.value.isReadAlongSuspended)
            assertEquals(place, verse(40).getUnclippedBoundsInRoot())
            assertEquals(result, readerState.value.focusedReference)
        }

    @Test
    fun `a new session follows from its first verse although a search jump landed before the last one had audio`() =
        readAlongTest { lyrics ->
            val heldAudio = landOnGenesis2Verse40BeforeAudio()
            lyrics.onAction(ReaderLyricsViewModel.Action.Release)
            heldAudio.complete(genesis2Audio())
            sync()
            verse(40).assertIsDisplayed()

            lyrics.onAction(ReaderLyricsViewModel.Action.Open)
            sync()

            assertAtTop(1)
        }

    /** Steps to Genesis 2, whose text shows from verse 1 while its audio loads. Returns the held audio lookup. */
    private fun ReaderLyricsFixture.stepToGenesis2BeforeAudio(): CompletableDeferred<AudioBibleChapter?> {
        val heldAudio = holdChapter("a", genesis2)
        drawerControl("Next chapter").performClick()
        sync()

        assertEquals(genesis2, readerState.value.bibleReference)
        verse(1).assertIsDisplayed()
        bar.assertDoesNotExist()
        return heldAudio
    }

    @Test
    fun `text scrolled by hand while the audio loads stays put once it arrives, until a seek`() =
        readAlongTest { lyrics ->
            val heldAudio = stepToGenesis2BeforeAudio()
            swipeText(isUp = true)
            verse(1).assertDoesNotExist()
            val lowest = lowestVisibleVerse()
            val place = verse(lowest).getUnclippedBoundsInRoot()

            heldAudio.complete(genesis2Audio())
            sync()

            assertEquals(
                listOf(BibleReference(VERSION_ID, "GEN", 2, 1)),
                lyrics.state.value
                    .readAlongVerse(genesis2)
                    ?.references,
            )
            assertEquals(place, verse(lowest).getUnclippedBoundsInRoot())
            playTo(2)
            assertEquals(place, verse(lowest).getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `text nudged while the audio loads still follows when verse 1 is in view as it arrives`() =
        readAlongTest { lyrics ->
            val heldAudio = stepToGenesis2BeforeAudio()
            val top = verse(1).getUnclippedBoundsInRoot().top
            dragText(byY = -80f)
            verse(1).assertIsDisplayed()
            assertTrue(verse(1).getUnclippedBoundsInRoot().top < top)
            assertTrue(lyrics.state.value.isReadAlongSuspended)

            heldAudio.complete(genesis2Audio())
            sync()
            assertFalse(lyrics.state.value.isReadAlongSuspended)

            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `text scrolled by an accessibility service while the audio loads stays put once it arrives, until a seek`() =
        readAlongTest { lyrics ->
            val heldAudio = stepToGenesis2BeforeAudio()
            assertFalse(lyrics.state.value.isReadAlongSuspended)
            scrollTextByAction(byY = 1_500f)
            verse(1).assertDoesNotExist()
            verse(42).assertIsDisplayed()
            val place = verse(42).getUnclippedBoundsInRoot()

            heldAudio.complete(genesis2Audio())
            sync()

            assertEquals(place, verse(42).getUnclippedBoundsInRoot())
            playTo(2)
            assertEquals(place, verse(42).getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `text an accessibility service nudged while the audio loads follows when verse 1 is in view as it arrives`() =
        readAlongTest { lyrics ->
            val heldAudio = stepToGenesis2BeforeAudio()
            val top = verse(1).getUnclippedBoundsInRoot().top
            scrollTextByAction(byY = 40f)
            verse(1).assertIsDisplayed()
            assertTrue(verse(1).getUnclippedBoundsInRoot().top < top)
            assertTrue(lyrics.state.value.isReadAlongSuspended)

            heldAudio.complete(genesis2Audio())
            sync()
            assertFalse(lyrics.state.value.isReadAlongSuspended)

            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `text scrolled by an accessibility service during the narration stops following until a seek`() =
        readAlongTest { lyrics ->
            scrollTextByAction(byY = 1_500f)
            verse(1).assertDoesNotExist()
            assertTrue(lyrics.state.value.isReadAlongSuspended)
            val place = verse(42).getUnclippedBoundsInRoot()

            playTo(2)
            assertEquals(place, verse(42).getUnclippedBoundsInRoot())

            stepToVerse(3)
            assertAtTop(3)
        }

    @Test
    fun `a chapter step while the text is still scrolling to a verse follows the new chapter`() =
        readAlongTest { lyrics ->
            val heldAudio = holdChapter("a", genesis2)
            composeTestRule.mainClock.autoAdvance = false
            transport.tick(29 * VERSE_MILLIS)
            repeat(12) { if (!list.fetchSemanticsNode().isScrolled) composeTestRule.mainClock.advanceTimeByFrame() }
            assertTrue(list.fetchSemanticsNode().isScrolled)
            verse(30).assertDoesNotExist()

            lyrics.onAction(ReaderLyricsViewModel.Action.GoToAdjacentChapter(isNext = true))
            composeTestRule.mainClock.autoAdvance = true
            sync()

            assertEquals(genesis2, readerState.value.bibleReference)
            assertFalse(lyrics.state.value.isReadAlongSuspended)
            heldAudio.complete(genesis2Audio())
            sync()
            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `text restyled while the audio loads keeps the reader's place and still follows`() =
        readAlongTest { lyrics ->
            val heldAudio = stepToGenesis2BeforeAudio()

            readerState.update { it.copy(fontSize = 30.sp) }
            sync()

            assertFalse(lyrics.state.value.isReadAlongSuspended)
            heldAudio.complete(genesis2Audio())
            sync()
            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `Play after an accessibility service scrolled the text with no session follows from verse 1`() =
        readAlongTest(
            beforePlay = {
                scrollTextByAction(byY = 1_500f)
                scrollTextByAction(byY = -150f)
                verse(1).assertDoesNotExist()
            },
        ) {
            assertAtTop(1)

            playTo(40)
            assertAtTop(40)
        }

    @Test
    fun `Play after scrolling the text by hand with no session follows from verse 1`() =
        readAlongTest(
            beforePlay = {
                repeat(2) { swipeText(isUp = true) }
                dragText(byY = 150f)
                verse(1).assertDoesNotExist()
            },
        ) {
            assertAtTop(1)

            playTo(40)
            assertAtTop(40)
        }

    /** Opens [verse] as a search result does, and closes the search sheet, which leaves the verse focused. */
    private fun openSearchResult(verse: BibleReference) {
        readerState.update {
            it.copy(
                bibleReference = BibleReference(VERSION_ID, verse.bookUSFM, verse.chapter),
                scrollTargetReference = verse,
            )
        }
        composeTestRule.waitForIdle()
        readerState.update { it.copy(focusedReference = verse) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `Play after opening a search result clears its focus and follows from verse 1`() {
        val result = BibleReference(VERSION_ID, "GEN", 1, 40)
        readAlongTest(
            beforePlay = {
                openSearchResult(result)
                verse(40).assertIsDisplayed()
                verse(1).assertDoesNotExist()
                assertEquals(result, readerState.value.focusedReference)
            },
        ) {
            assertNull(readerState.value.focusedReference)
            assertAtTop(1)

            playTo(30)
            assertAtTop(30)
        }
    }

    @Test
    fun `Play pressed before a search result lands still follows the narration`() {
        val held = CompletableDeferred<List<BibleTextBlock>>()
        readAlongTest(
            blocks = { held.await() },
            beforePlay = { openSearchResult(BibleReference(VERSION_ID, "GEN", 1, 40)) },
        ) { lyrics ->
            held.complete((1..60).map { block(it) })
            sync()

            assertNull(readerState.value.scrollTargetReference)
            assertFalse(lyrics.state.value.isReadAlongSuspended)
            assertAtTop(1)
        }
    }

    @Test
    fun `Play after a session that ended on a search result clears its focus and follows from verse 1`() =
        readAlongTest { lyrics ->
            val result = BibleReference(VERSION_ID, "GEN", 1, 40)
            openSearchResult(result)
            playTo(2)
            verse(40).assertIsDisplayed()
            lyrics.onAction(ReaderLyricsViewModel.Action.Release)
            sync()
            assertEquals(result, readerState.value.focusedReference)

            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            assertNull(readerState.value.focusedReference)
            assertAtTop(1)
        }

    @Test
    fun `moving playback clears the focus of a search result opened during the session and follows again`() {
        val result = BibleReference(VERSION_ID, "GEN", 1, 40)
        val moves =
            listOf<Pair<Int, ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit>>(
                3 to { stepToVerse(3) },
                5 to { stepToVerse(5) },
                31 to { lyrics ->
                    lyrics.onAction(ReaderLyricsViewModel.Action.Seek(0.5f))
                    sync()
                },
            )
        readAlongTest { lyrics ->
            moves.forEach { (destination, move) ->
                playTo(4)
                openSearchResult(result)
                verse(40).assertIsDisplayed()
                playTo(4)
                assertEquals(result, readerState.value.focusedReference)

                move(lyrics)

                assertNull(readerState.value.focusedReference)
                assertAtTop(destination)
                assertBarBeside(destination)
            }
        }
    }

    @Test
    fun `a search result opened after a seek stays focused while playback moves on and the screen is recreated`() =
        readAlongTest { lyrics ->
            val result = BibleReference(VERSION_ID, "GEN", 1, 40)
            stepToVerse(2)
            assertTrue(lyrics.state.value.seekCount > 0)
            openSearchResult(result)

            playTo(3)
            assertEquals(result, readerState.value.focusedReference)
            restorationTester.emulateSavedInstanceStateRestore()
            sync()
            playTo(4)

            assertEquals(result, readerState.value.focusedReference)
            verse(40).assertIsDisplayed()
        }

    @Test
    fun `expanding and collapsing the drawer keeps a search result opened during the session focused`() =
        readAlongTest { lyrics ->
            val result = BibleReference(VERSION_ID, "GEN", 1, 40)
            openSearchResult(result)

            listOf("Collapse audio controls", "Expand audio controls").forEach { label ->
                composeTestRule
                    .onNode(hasContentDescription(label) and !hasAnyAncestor(hasTestTag(READER_AUDIO_DRAWER_TAG)))
                    .performClick()
                sync()
            }

            assertTrue(lyrics.state.value.isDrawerExpanded)
            assertEquals(result, readerState.value.focusedReference)
            verse(40).assertIsDisplayed()
        }

    @Test
    fun `text the reader scrolled away stays put when the screen is recreated, until a seek`() =
        readAlongTest { lyrics ->
            playTo(20)
            list.performTouchInput { swipeUp(durationMillis = 2_000) }
            composeTestRule.waitForIdle()
            verse(20).assertDoesNotExist()
            val lowest = lowestVisibleVerse()
            val place = verse(lowest).getUnclippedBoundsInRoot()

            restorationTester.emulateSavedInstanceStateRestore()
            sync()

            assertTrue(lyrics.state.value.isReadAlongSuspended)
            assertEquals(place, verse(lowest).getUnclippedBoundsInRoot())
            playTo(21)
            assertEquals(place, verse(lowest).getUnclippedBoundsInRoot())

            stepToVerse(22)
            assertAtTop(22)
            playTo(50)
            assertAtTop(50)
        }

    @Test
    fun `a seek made while the screen is recreated scrolls the restored text to the verse`() {
        var suspendedAtSeek: Boolean? = null
        readAlongTest(
            onScreenDisposed = { lyrics ->
                if (suspendedAtSeek == null) {
                    suspendedAtSeek = lyrics.state.value.isReadAlongSuspended
                    lyrics.onAction(ReaderLyricsViewModel.Action.GoToVerse(isNext = true))
                }
            },
        ) { lyrics ->
            playTo(20)
            list.performTouchInput { swipeUp(durationMillis = 2_000) }
            composeTestRule.waitForIdle()
            verse(20).assertDoesNotExist()

            restorationTester.emulateSavedInstanceStateRestore()
            sync()

            assertEquals(true, suspendedAtSeek)
            assertFalse(lyrics.state.value.isReadAlongSuspended)
            assertAtTop(21)
            playTo(50)
            assertAtTop(50)
        }
    }

    @Test
    fun `scrolling to a covered verse is not held up by the drawer still sliding up`() =
        readAlongTest { lyrics ->
            lyrics.onAction(ReaderLyricsViewModel.Action.Back)
            sync()
            val number = lowestVisibleVerse()
            playTo(number)
            composeTestRule.mainClock.autoAdvance = false

            lyrics.onAction(ReaderLyricsViewModel.Action.ToggleControls)
            val tops =
                List(60) {
                    composeTestRule.mainClock.advanceTimeByFrame()
                    verse(number).getUnclippedBoundsInRoot().top
                }
            composeTestRule.mainClock.autoAdvance = true
            composeTestRule.waitForIdle()

            assertAtTop(number)
            assertEquals(tops.sortedDescending(), tops)
            val frameCountOfScroll = tops.count { it < tops.first() && it > tops.last() + 1.dp }
            assertTrue(frameCountOfScroll in 4..20, "the scroll took $frameCountOfScroll frames: $tops")
        }

    @Test
    fun `a scroll made before the audio arrives is reported unless a jump is still being placed`() {
        val reports = mutableListOf<Boolean>()
        val isScrollPending = mutableStateOf(true)
        val layoutState = mockk<BibleTextLayoutState>(relaxed = true)
        composeTestRule.setContent {
            val listState = rememberLazyListState()
            LazyColumn(state = listState) { items(60) { Text("Verse text $it") } }
            ReadAlongOverlay(
                verse = null,
                seekCount = 0,
                chapterReference = genesis1,
                isVersionRightToLeft = false,
                isDrawerExpanded = false,
                horizontalMargin = 32.dp,
                listState = listState,
                layoutState = layoutState,
                leadingItemCount = 0,
                isChapterLoaded = true,
                externalScrollTarget = null,
                isScrollPending = isScrollPending.value,
                isSuspended = false,
                onSuspendedChange = reports::add,
            )
        }

        scrollTextByAction(100f)
        assertTrue(list.fetchSemanticsNode().isScrolled)
        assertEquals(emptyList(), reports)

        isScrollPending.value = false
        composeTestRule.waitForIdle()
        scrollTextByAction(100f)
        assertEquals(listOf(true), reports)
    }
}
