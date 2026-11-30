package com.youversion.platform.ui.views

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import app.cash.turbine.test
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.api.HighlightsApi
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.highlights.models.BibleHighlight
import com.youversion.platform.core.utilities.exceptions.BibleVersionApiException
import com.youversion.platform.ui.theme.Charcoal
import com.youversion.platform.ui.theme.PureWhite
import com.youversion.platform.ui.theme.TrueBlack
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleTextCategory
import com.youversion.platform.ui.views.rendering.BibleTextCategoryAttribute
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BibleTextTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val mockVersionRepository = mockk<BibleVersionRepository>()
    private val mockChapterRepository = mockk<BibleChapterRepository>()
    private val mockHighlightsApi = mockk<HighlightsApi>(relaxed = true)
    private val highlightsRepository = BibleHighlightsRepository(api = mockHighlightsApi)

    private val chapterReference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1)

    private val testReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
            verse = 1,
        )

    private val ltrVersion = BibleVersion(id = 1, abbreviation = "KJV", textDirection = "ltr")
    private val rtlVersion = BibleVersion(id = 1, abbreviation = "KJV", textDirection = "rtl")

    private fun annotatedBlock(
        text: String,
        referenceAnnotation: String? = null,
        marginTop: Dp = 8.dp,
        firstLineHeadIndent: Int = 0,
        headIndent: Int = 0,
        footnoteMarkerRange: IntRange? = null,
        footnotes: List<AnnotatedString> = emptyList(),
    ): BibleTextBlock {
        val annotatedText =
            buildAnnotatedString {
                append(text)
                if (referenceAnnotation != null) {
                    addStringAnnotation(
                        tag = BibleReferenceAttribute.NAME,
                        annotation = referenceAnnotation,
                        start = 0,
                        end = text.length,
                    )
                }
                if (footnoteMarkerRange != null) {
                    addStringAnnotation(
                        tag = BibleTextCategoryAttribute.NAME,
                        annotation = BibleTextCategory.FOOTNOTE_MARKER.name,
                        start = footnoteMarkerRange.first,
                        end = footnoteMarkerRange.last + 1,
                    )
                }
            }
        return BibleTextBlock(
            id = UUID.randomUUID(),
            rows = emptyList(),
            text = annotatedText,
            chapter = 1,
            firstLineHeadIndent = firstLineHeadIndent,
            headIndent = headIndent,
            marginTop = marginTop,
            marginBottom = 0.dp,
            alignment = TextAlign.Start,
            footnotes = footnotes,
        )
    }

    private fun BibleTextBlock.modified(
        text: AnnotatedString = this.text,
        rows: List<List<AnnotatedString>> = this.rows,
    ) = BibleTextBlock(
        id = id,
        text = text,
        chapter = chapter,
        rows = rows,
        firstLineHeadIndent = firstLineHeadIndent,
        headIndent = headIndent,
        marginTop = marginTop,
        marginBottom = marginBottom,
        alignment = alignment,
        footnotes = footnotes,
    )

    /** Where the block's first glyph sits within the text, which is the first-line indent. */
    private fun SemanticsNodeInteraction.firstLineIndentPx(): Float {
        val layoutResults = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layoutResults)
        return layoutResults.first().getHorizontalPosition(offset = 0, usePrimaryDirection = true)
    }

    // region convertToEnumeration

    @Test
    fun `zero converts to a`() {
        assertEquals("a", 0.convertToEnumeration())
    }

    @Test
    fun `one converts to b`() {
        assertEquals("b", 1.convertToEnumeration())
    }

    @Test
    fun `twenty five converts to z`() {
        assertEquals("z", 25.convertToEnumeration())
    }

    @Test
    fun `values greater than twenty five clamp to z`() {
        assertEquals("z", 26.convertToEnumeration())
        assertEquals("z", 100.convertToEnumeration())
    }

    // endregion

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
        PlatformKoinGraph.start(
            listOf(
                module {
                    single { mockVersionRepository }
                    single { mockChapterRepository }
                    single { highlightsRepository }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        highlightsRepository.clearCachedHighlights()
        PlatformKoinGraph.stop()
        unmockkObject(BibleVersionRendering)
    }

    // region Loading Phase Transitions

    @Test
    fun `transitions to SUCCESS when textBlocks returns non-null`() {
        val phaseFlow = MutableSharedFlow<BibleTextLoadingPhase>(replay = 10)
        val textBlocksDeferred = CompletableDeferred<List<BibleTextBlock>?>()
        composeTestRule.mainClock.autoAdvance = false
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } coAnswers { textBlocksDeferred.await() }

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onStateChange = { phaseFlow.tryEmit(it) },
            )
        }
        composeTestRule.mainClock.advanceTimeBy(1000)
        textBlocksDeferred.complete(listOf(annotatedBlock("In the beginning")))
        composeTestRule.mainClock.advanceTimeBy(1000)

        runBlocking {
            phaseFlow.test {
                assertEquals(BibleTextLoadingPhase.INACTIVE, awaitItem())
                assertEquals(BibleTextLoadingPhase.LOADING, awaitItem())
                assertEquals(BibleTextLoadingPhase.SUCCESS, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `transitions to FAILED when textBlocks returns null`() {
        val phaseFlow = MutableSharedFlow<BibleTextLoadingPhase>(replay = 10)
        val textBlocksDeferred = CompletableDeferred<List<BibleTextBlock>?>()
        composeTestRule.mainClock.autoAdvance = false
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } coAnswers { textBlocksDeferred.await() }

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onStateChange = { phaseFlow.tryEmit(it) },
            )
        }
        composeTestRule.mainClock.advanceTimeBy(1000)
        textBlocksDeferred.complete(null)
        composeTestRule.mainClock.advanceTimeBy(1000)

        runBlocking {
            phaseFlow.test {
                assertEquals(BibleTextLoadingPhase.INACTIVE, awaitItem())
                assertEquals(BibleTextLoadingPhase.LOADING, awaitItem())
                assertEquals(BibleTextLoadingPhase.FAILED, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `transitions to NOT_PERMITTED when BibleVersionApiException is thrown`() {
        val phaseFlow = MutableSharedFlow<BibleTextLoadingPhase>(replay = 10)
        composeTestRule.mainClock.autoAdvance = false
        val versionDeferred = CompletableDeferred<BibleVersion>()
        coEvery { mockVersionRepository.version(any()) } coAnswers { versionDeferred.await() }
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns null

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onStateChange = { phaseFlow.tryEmit(it) },
            )
        }
        composeTestRule.mainClock.advanceTimeBy(1000)
        versionDeferred.completeExceptionally(
            BibleVersionApiException(BibleVersionApiException.Reason.NOT_PERMITTED),
        )
        composeTestRule.mainClock.advanceTimeBy(1000)

        runBlocking {
            phaseFlow.test {
                assertEquals(BibleTextLoadingPhase.INACTIVE, awaitItem())
                assertEquals(BibleTextLoadingPhase.LOADING, awaitItem())
                assertEquals(BibleTextLoadingPhase.NOT_PERMITTED, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `transitions to FAILED when generic exception is thrown`() {
        val phaseFlow = MutableSharedFlow<BibleTextLoadingPhase>(replay = 10)
        composeTestRule.mainClock.autoAdvance = false
        val versionDeferred = CompletableDeferred<BibleVersion>()
        coEvery { mockVersionRepository.version(any()) } coAnswers { versionDeferred.await() }
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns null

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onStateChange = { phaseFlow.tryEmit(it) },
            )
        }
        composeTestRule.mainClock.advanceTimeBy(1000)
        versionDeferred.completeExceptionally(RuntimeException("Network error"))
        composeTestRule.mainClock.advanceTimeBy(1000)

        runBlocking {
            phaseFlow.test {
                assertEquals(BibleTextLoadingPhase.INACTIVE, awaitItem())
                assertEquals(BibleTextLoadingPhase.LOADING, awaitItem())
                assertEquals(BibleTextLoadingPhase.FAILED, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `transitions to INACTIVE when CancellationException is thrown`() {
        val phaseFlow = MutableSharedFlow<BibleTextLoadingPhase>(replay = 10)
        composeTestRule.mainClock.autoAdvance = false
        val versionDeferred = CompletableDeferred<BibleVersion>()
        coEvery { mockVersionRepository.version(any()) } coAnswers { versionDeferred.await() }

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onStateChange = { phaseFlow.tryEmit(it) },
            )
        }
        composeTestRule.mainClock.advanceTimeBy(1000)
        versionDeferred.completeExceptionally(CancellationException("cancelled"))
        composeTestRule.mainClock.advanceTimeBy(1000)

        runBlocking {
            phaseFlow.test {
                assertEquals(BibleTextLoadingPhase.INACTIVE, awaitItem())
                assertEquals(BibleTextLoadingPhase.LOADING, awaitItem())
                assertEquals(BibleTextLoadingPhase.INACTIVE, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    // endregion

    // region Placeholder and Content Visibility

    @Test
    fun `placeholder is shown when loading phase is not SUCCESS`() {
        var lastPhase: BibleTextLoadingPhase? = null
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            null

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onStateChange = { lastPhase = it },
            )
        }
        composeTestRule.waitForIdle()

        assertEquals(BibleTextLoadingPhase.FAILED, lastPhase)
        composeTestRule
            .onNodeWithText(
                "We’re having difficulties with your connection. Please download a Bible version when you’re online.",
            ).assertIsDisplayed()
    }

    @Test
    fun `content is shown when loading phase is SUCCESS`() {
        var lastPhase: BibleTextLoadingPhase? = null
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(annotatedBlock("In the beginning God created"))

        composeTestRule.setContent {
            BibleText(reference = testReference, onStateChange = { lastPhase = it })
        }
        composeTestRule.waitForIdle()

        assertEquals(BibleTextLoadingPhase.SUCCESS, lastPhase)
        composeTestRule.onNodeWithText("In the beginning God created").assertIsDisplayed()
    }

    // endregion

    // region Blank Block Filtering

    @Test
    fun `blank blocks are filtered from visible blocks`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val blocks =
            listOf(
                annotatedBlock("Visible block"),
                annotatedBlock(""),
                annotatedBlock("   "),
                annotatedBlock("Another visible block"),
            )
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            blocks

        composeTestRule.setContent {
            BibleText(reference = testReference)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Visible block").assertIsDisplayed()
        composeTestRule.onNodeWithText("Another visible block").assertIsDisplayed()
        composeTestRule.onNodeWithText("").assertIsNotDisplayed()
        composeTestRule.onNodeWithText("   ").assertIsNotDisplayed()
    }

    // endregion

    // region Reload Behavior

    @Test
    fun `reloads when reference changes`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(annotatedBlock("First load"))

        var currentReference = testReference
        composeTestRule.setContent {
            BibleText(reference = currentReference)
        }
        composeTestRule.waitForIdle()

        val secondReference =
            BibleReference(
                versionId = 1,
                bookUSFM = "GEN",
                chapter = 2,
                verse = 1,
            )

        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                eq(secondReference),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(annotatedBlock("Second load"))

        currentReference = secondReference
        composeTestRule.waitForIdle()

        coVerify(atLeast = 1) { mockVersionRepository.version(any()) }
    }

    @Test
    @OptIn(PlatformInternalApi::class)
    fun `does not offer the chapter just left as the blocks of the one asked for`() {
        val secondReference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 2, verse = 1)
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                eq(testReference),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(annotatedBlock("In the beginning", referenceAnnotation = "1:GEN:1:1"))
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                eq(secondReference),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(annotatedBlock("In the second chapter", referenceAnnotation = "1:GEN:2:1"))

        var currentReference by mutableStateOf(testReference)
        val statesByReference = mutableListOf<Pair<BibleReference, BibleTextBlocksState>>()
        composeTestRule.setContent {
            val reference = currentReference
            val state = rememberBibleTextBlocksState(reference = reference)
            // Read where a host reads it: after the composition that produced it, alongside every other effect
            // the same frame starts, and so before the load this reference asked for has run.
            SideEffect {
                statesByReference += reference to state
            }
        }
        composeTestRule.waitForIdle()

        val firstChapterIndex =
            statesByReference
                .last { (reference, _) -> reference == testReference }
                .second
                .indexOfBlockContaining(testReference)
        assertEquals(0, firstChapterIndex)

        currentReference = secondReference
        composeTestRule.waitForIdle()

        val statesForSecondReference =
            statesByReference.filter { (reference, _) -> reference == secondReference }.map { it.second }
        assertTrue(statesForSecondReference.isNotEmpty())
        assertTrue(statesForSecondReference.all { it.indexOfBlockContaining(testReference) == null })
    }

    private fun loadedState(vararg blocks: BibleTextBlock): BibleTextBlocksState {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns blocks.toList()

        lateinit var state: BibleTextBlocksState
        composeTestRule.setContent {
            state = rememberBibleTextBlocksState(reference = chapterReference)
        }
        composeTestRule.waitForIdle()
        return state
    }

    @Test
    fun `a range is found in the first block holding any verse of it`() {
        val state =
            loadedState(
                annotatedBlock("In the beginning", referenceAnnotation = "1:GEN:1:1"),
                annotatedBlock("And the earth", referenceAnnotation = "1:GEN:1:2"),
                annotatedBlock("And God said", referenceAnnotation = "1:GEN:1:3"),
            )

        val verses2to3 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verseStart = 2, verseEnd = 3)

        assertEquals(1, state.indexOfBlockContaining(verses2to3))
    }

    @Test
    fun `a verse split across blocks is found in the first of them`() {
        val state =
            loadedState(
                annotatedBlock("In the beginning", referenceAnnotation = "1:GEN:1:1"),
                annotatedBlock("And the earth", referenceAnnotation = "1:GEN:1:2"),
                annotatedBlock("was without form", referenceAnnotation = "1:GEN:1:2"),
            )

        val verse2 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2)

        assertEquals(1, state.indexOfBlockContaining(verse2))
    }

    // endregion

    // region Verse Tap

    @Test
    fun `verse tap invokes onVerseTap with parsed BibleReference`() {
        var tappedReference: BibleReference? = null
        var tappedPosition: Offset? = null
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val block = annotatedBlock("In the beginning", referenceAnnotation = "1:GEN:1:1")
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(block)

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onVerseTap = { ref, pos ->
                    tappedReference = ref
                    tappedPosition = pos
                },
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("In the beginning").performTouchInput { click(centerLeft) }
        composeTestRule.waitForIdle()

        assertTrue(tappedReference != null)
        assertEquals(1, tappedReference.versionId)
        assertEquals("GEN", tappedReference.bookUSFM)
        assertEquals(1, tappedReference.chapter)
        assertEquals(1, tappedReference.verseStart)
        assertEquals(1, tappedReference.verseEnd)
        assertTrue(tappedPosition != null)
    }

    // endregion

    // region Table Blocks

    @Test
    fun `table blocks render rows and columns`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val tableBlock =
            BibleTextBlock(
                id = UUID.randomUUID(),
                text = AnnotatedString(""),
                chapter = 1,
                rows =
                    listOf(
                        listOf(AnnotatedString("Cell 1"), AnnotatedString("Cell 2")),
                        listOf(AnnotatedString("Cell 3"), AnnotatedString("Cell 4")),
                    ),
                firstLineHeadIndent = 0,
                headIndent = 0,
                marginTop = 8.dp,
                marginBottom = 0.dp,
                alignment = TextAlign.Start,
                footnotes = emptyList(),
            )

        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(tableBlock)

        composeTestRule.setContent {
            BibleText(reference = testReference)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Cell 1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cell 2").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cell 3").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cell 4").assertIsDisplayed()
    }

    @Test
    fun `table cell tap invokes onVerseTap with parsed BibleReference`() {
        var tappedReference: BibleReference? = null
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val cellText =
            buildAnnotatedString {
                append("Selah")
                addStringAnnotation(
                    tag = BibleReferenceAttribute.NAME,
                    annotation = "1:GEN:1:3",
                    start = 0,
                    end = 5,
                )
            }
        val tableBlock =
            BibleTextBlock(
                id = UUID.randomUUID(),
                text = AnnotatedString(""),
                chapter = 1,
                rows = listOf(listOf(cellText)),
                firstLineHeadIndent = 0,
                headIndent = 0,
                marginTop = 8.dp,
                marginBottom = 0.dp,
                alignment = TextAlign.Start,
                footnotes = emptyList(),
            )

        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(tableBlock)

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onVerseTap = { ref, _ -> tappedReference = ref },
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Selah").performTouchInput { click(centerLeft) }
        composeTestRule.waitForIdle()

        assertTrue(tappedReference != null)
        assertEquals(1, tappedReference.versionId)
        assertEquals("GEN", tappedReference.bookUSFM)
        assertEquals(1, tappedReference.chapter)
        assertEquals(3, tappedReference.verseStart)
        assertEquals(3, tappedReference.verseEnd)
    }

    // endregion

    // region StandardPlaceholder

    @Test
    fun `StandardPlaceholder INACTIVE shows nothing`() {
        composeTestRule.setContent {
            StandardPlaceholder(phase = BibleTextLoadingPhase.INACTIVE)
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assertDoesNotExist()
        composeTestRule
            .onNodeWithText(
                "We’re having difficulties with your connection. Please download a Bible version when you’re online.",
            ).assertDoesNotExist()
        composeTestRule
            .onNodeWithText(
                "Your previously selected Bible version is unavailable. Please switch to another one.",
            ).assertDoesNotExist()
    }

    @Test
    fun `StandardPlaceholder LOADING shows CircularProgressIndicator`() {
        composeTestRule.setContent {
            StandardPlaceholder(phase = BibleTextLoadingPhase.LOADING)
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText(
                "We’re having difficulties with your connection. Please download a Bible version when you’re online.",
            ).assertDoesNotExist()
        composeTestRule
            .onNodeWithText(
                "Your previously selected Bible version is unavailable. Please switch to another one.",
            ).assertDoesNotExist()
        composeTestRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assertExists()
    }

    @Test
    fun `StandardPlaceholder NOT_PERMITTED shows version unavailable message`() {
        composeTestRule.setContent {
            StandardPlaceholder(phase = BibleTextLoadingPhase.NOT_PERMITTED)
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("Version unavailable")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(
                "Your previously selected Bible version is unavailable. Please switch to another one.",
            ).assertIsDisplayed()
    }

    @Test
    fun `StandardPlaceholder FAILED shows offline message`() {
        composeTestRule.setContent {
            StandardPlaceholder(phase = BibleTextLoadingPhase.FAILED)
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("Offline")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(
                "We’re having difficulties with your connection. Please download a Bible version when you’re online.",
            ).assertIsDisplayed()
    }

    @Test
    fun `StandardPlaceholder SUCCESS shows nothing`() {
        composeTestRule.setContent {
            StandardPlaceholder(phase = BibleTextLoadingPhase.SUCCESS)
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assertDoesNotExist()
        composeTestRule
            .onNodeWithText(
                "We’re having difficulties with your connection. Please download a Bible version when you’re online.",
            ).assertDoesNotExist()
        composeTestRule
            .onNodeWithText(
                "Your previously selected Bible version is unavailable. Please switch to another one.",
            ).assertDoesNotExist()
    }

    // endregion

    // region Text Direction

    private fun setBibleTextContent(
        version: BibleVersion,
        blocks: List<BibleTextBlock>,
        deviceDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        coEvery { mockVersionRepository.version(any()) } returns version
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns blocks

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides deviceDirection) {
                BibleText(reference = testReference)
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a right-to-left version renders a block starting with Latin text right to left`() {
        setBibleTextContent(rtlVersion, listOf(annotatedBlock("Selah שלום")))

        assertEquals(ResolvedTextDirection.Rtl, textLayout("Selah שלום").getParagraphDirection(0))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a left-to-right version renders a block starting with Hebrew text left to right`() {
        setBibleTextContent(ltrVersion, listOf(annotatedBlock("שלום Selah")))

        assertEquals(ResolvedTextDirection.Ltr, textLayout("שלום Selah").getParagraphDirection(0))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a right-to-left version renders a block starting with Latin text right to left on a right-to-left device`() {
        setBibleTextContent(rtlVersion, listOf(annotatedBlock("Selah שלום")), LayoutDirection.Rtl)

        assertEquals(ResolvedTextDirection.Rtl, textLayout("Selah שלום").getParagraphDirection(0))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a left-to-right version renders a block starting with Hebrew text left to right on a right-to-left device`() {
        setBibleTextContent(ltrVersion, listOf(annotatedBlock("שלום Selah")), LayoutDirection.Rtl)

        assertEquals(ResolvedTextDirection.Ltr, textLayout("שלום Selah").getParagraphDirection(0))
    }

    @Test
    fun `a right-to-left version places a table's first cell on the right`() {
        setBibleTextContent(
            rtlVersion,
            listOf(
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    text = AnnotatedString(""),
                    chapter = 1,
                    rows = listOf(listOf(AnnotatedString("Cell 1"), AnnotatedString("Cell 2"))),
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 8.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = emptyList(),
                ),
            ),
        )

        val first = composeTestRule.onNodeWithText("Cell 1").getBoundsInRoot()
        val second = composeTestRule.onNodeWithText("Cell 2").getBoundsInRoot()
        assertTrue(first.left > second.left)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a right-to-left version renders a scrolling block starting with Latin text right to left`() {
        setContentWithBlock(verses = listOf("Selah שלום"), version = rtlVersion)

        assertEquals(ResolvedTextDirection.Rtl, textLayout("Selah שלום").getParagraphDirection(0))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a left-to-right version renders a scrolling block starting with Hebrew text left to right`() {
        setContentWithBlock(verses = listOf("שלום Selah"), version = ltrVersion)

        assertEquals(ResolvedTextDirection.Ltr, textLayout("שלום Selah").getParagraphDirection(0))
    }

    // endregion

    // region Reload on textOptions Change

    @Test
    fun `reloads when textOptions change`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(annotatedBlock("Text content"))

        var textOptions by mutableStateOf(BibleTextOptions())
        composeTestRule.setContent {
            BibleText(reference = testReference, textOptions = textOptions)
        }
        composeTestRule.waitForIdle()

        textOptions = BibleTextOptions(fontFamily = FontFamily.Monospace)
        composeTestRule.waitForIdle()

        coVerify(atLeast = 2) {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        }
    }

    @Test
    fun `a restyle that fails keeps the chapter as it was`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("Text content")) andThenThrows RuntimeException("offline")

        var fontSize by mutableStateOf(16.sp)
        lateinit var state: BibleTextBlocksState
        composeTestRule.setContent {
            state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            LazyColumn { bibleTextBlocks(state = state) }
        }
        composeTestRule.waitForIdle()

        fontSize = 24.sp
        composeTestRule.waitForIdle()

        assertEquals(BibleTextLoadingPhase.SUCCESS, state.loadingPhase)
        composeTestRule.onNodeWithText("Text content").assertExists()
    }

    @Test
    fun `a restyle never reports loading once the chapter has loaded`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            delay(100)
            listOf(annotatedBlock("Text content"))
        }

        val phases = mutableListOf<BibleTextLoadingPhase>()
        var fontSize by mutableStateOf(16.sp)
        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                textOptions = BibleTextOptions(fontSize = fontSize),
                onStateChange = { phases += it },
            )
        }
        composeTestRule.mainClock.advanceTimeBy(200)
        assertEquals(BibleTextLoadingPhase.SUCCESS, phases.last())
        val phasesBeforeRestyle = phases.size

        fontSize = 24.sp
        composeTestRule.mainClock.advanceTimeBy(50)
        composeTestRule.onNodeWithText("Text content").assertExists()
        composeTestRule.mainClock.advanceTimeBy(200)

        assertEquals(
            BibleTextOptions(fontSize = 24.sp).resolvedLineHeight,
            textLayout("Text content").layoutInput.style.lineHeight,
        )
        assertEquals(emptyList(), phases.drop(phasesBeforeRestyle))
    }

    @Test
    fun `a restyle that fails reports no change and keeps drawing with the options the chapter loaded with`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("Text content")) andThenThrows RuntimeException("offline")

        val phases = mutableListOf<BibleTextLoadingPhase>()
        var fontSize by mutableStateOf(16.sp)
        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                textOptions = BibleTextOptions(fontSize = fontSize),
                onStateChange = { phases += it },
            )
        }
        composeTestRule.waitForIdle()
        assertEquals(BibleTextLoadingPhase.SUCCESS, phases.last())
        val phasesBeforeRestyle = phases.size

        fontSize = 24.sp
        composeTestRule.waitForIdle()

        assertEquals(emptyList(), phases.drop(phasesBeforeRestyle))
        assertEquals(
            BibleTextOptions(fontSize = 16.sp).resolvedLineHeight,
            textLayout("Text content").layoutInput.style.lineHeight,
        )
    }

    @Test
    fun `changing the font size keeps the reader on the block they were reading`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            delay(100)
            (1..40).map { annotatedBlock("Verse $it", referenceAnnotation = "1:GEN:1:$it") }
        }

        var fontSize by mutableStateOf(16.sp)
        lateinit var listState: LazyListState
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            listState = rememberLazyListState()
            LazyColumn(state = listState, modifier = Modifier.height(200.dp)) {
                bibleTextBlocks(state = state)
            }
        }
        composeTestRule.mainClock.advanceTimeBy(200)
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        assertEquals(20, listState.firstVisibleItemIndex)

        fontSize = 24.sp
        composeTestRule.mainClock.advanceTimeBy(200)

        assertEquals(20, listState.firstVisibleItemIndex)
    }

    @Test
    fun `changing the font size keeps the reader on the line they were reading, during and after the restyle`() {
        val blockText = (1..60).joinToString("\n") { "Verse $it" }
        var loads = 0
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            if (loads++ > 0) delay(100)
            listOf(annotatedBlock(blockText, referenceAnnotation = "1:GEN:1:1"))
        }

        var fontSize by mutableStateOf(16.sp)
        lateinit var listState: LazyListState
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            val layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            LaunchedEffect(layoutState) { layoutState.keepReadingPosition(listState, leadingItemCount = 0) }
            LazyColumn(state = listState, modifier = Modifier.width(200.dp).height(200.dp)) {
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()

        fun lineAtTop(): Int {
            val layout = textLayout(blockText)
            return layout.getLineStart(
                layout.getLineForVerticalPosition(listState.firstVisibleItemScrollOffset.toFloat()),
            )
        }

        val initial = textLayout(blockText)
        val midLine = initial.getLineTop(10) + (initial.getLineBottom(10) - initial.getLineTop(10)) / 2
        composeTestRule.runOnIdle { listState.dispatchRawDelta(midLine) }
        composeTestRule.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        assertTrue(listState.firstVisibleItemScrollOffset > 0)
        val readingFrom = lineAtTop()

        composeTestRule.mainClock.autoAdvance = false
        fontSize = 24.sp
        composeTestRule.mainClock.advanceTimeBy(50)
        assertEquals(readingFrom, lineAtTop(), "the reader moved while the restyle was loading")

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.mainClock.advanceTimeBy(200)
        composeTestRule.waitForIdle()
        assertEquals(readingFrom, lineAtTop(), "the reader moved once the restyle landed")
    }

    @Test
    fun `shrinking the font from near the bottom of a line keeps the reader on that line every frame`() {
        val blockText = (1..60).joinToString("\n") { "Verse $it" }
        var loads = 0
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            if (loads++ > 0) delay(100)
            listOf(annotatedBlock(blockText, referenceAnnotation = "1:GEN:1:1"))
        }

        var fontSize by mutableStateOf(18.sp)
        lateinit var listState: LazyListState
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            val layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            LaunchedEffect(layoutState) { layoutState.keepReadingPosition(listState, leadingItemCount = 1) }
            LazyColumn(state = listState, modifier = Modifier.width(200.dp).height(200.dp)) {
                item { Spacer(Modifier.height(50.dp)) }
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()

        fun lineAtTop(): Int {
            assertEquals(1, listState.firstVisibleItemIndex)
            val layout = textLayout(blockText)
            return layout.getLineStart(
                layout.getLineForVerticalPosition(listState.firstVisibleItemScrollOffset.toFloat()),
            )
        }

        val initial = textLayout(blockText)
        val leadingHeight = with(composeTestRule.density) { 50.dp.toPx() }
        val nearBottom = initial.getLineTop(10) + (initial.getLineBottom(10) - initial.getLineTop(10)) * 0.9f
        composeTestRule.runOnIdle { listState.dispatchRawDelta(leadingHeight + nearBottom) }
        composeTestRule.waitForIdle()
        val readingFrom = lineAtTop()

        composeTestRule.mainClock.autoAdvance = false
        fontSize = 15.sp
        repeat(30) { frame ->
            composeTestRule.mainClock.advanceTimeByFrame()
            assertEquals(readingFrom, lineAtTop(), "the reader moved on frame $frame")
        }
    }

    @Test
    fun `shrinking the font from the top pixel of a line in a block with a fractional margin keeps that line`() {
        val blockText = (1..60).joinToString("\n") { "Verse $it" }
        var loads = 0
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            if (loads++ > 0) delay(100)
            listOf(
                annotatedBlock("Opening", referenceAnnotation = "1:GEN:1:1"),
                annotatedBlock(blockText, referenceAnnotation = "1:GEN:1:2", marginTop = 12.375.dp),
            )
        }

        var fontSize by mutableStateOf(18.sp)
        lateinit var listState: LazyListState
        lateinit var scope: CoroutineScope
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            val layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            scope = rememberCoroutineScope()
            LaunchedEffect(layoutState) { layoutState.keepReadingPosition(listState, leadingItemCount = 1) }
            LazyColumn(state = listState, modifier = Modifier.width(200.dp).height(200.dp)) {
                item { Spacer(Modifier.height(50.dp)) }
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()

        val marginTop = with(composeTestRule.density) { 12.375.dp.roundToPx() }

        fun lineAtTop(): Int {
            assertEquals(2, listState.firstVisibleItemIndex)
            val layout = textLayout(blockText)
            return layout.getLineStart(
                layout.getLineForVerticalPosition((listState.firstVisibleItemScrollOffset - marginTop).toFloat()),
            )
        }

        val topPixel = ceil(marginTop + textLayout(blockText).getLineTop(10)).toInt()
        composeTestRule.runOnIdle { scope.launch { listState.scrollToItem(2, topPixel) } }
        composeTestRule.waitForIdle()
        val readingFrom = lineAtTop()

        composeTestRule.mainClock.autoAdvance = false
        fontSize = 15.sp
        repeat(30) { frame ->
            composeTestRule.mainClock.advanceTimeByFrame()
            assertEquals(readingFrom, lineAtTop(), "the reader moved on frame $frame")
        }
    }

    @Test
    fun `scrolling away as a restyle lands does not pull the reader back when they return to that block`() {
        val firstText = (1..15).joinToString("\n") { "Verse $it" }
        val secondText = (1..60).joinToString("\n") { "Line $it" }
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            listOf(
                annotatedBlock(firstText, referenceAnnotation = "1:GEN:1:1"),
                annotatedBlock(secondText, referenceAnnotation = "1:GEN:1:2"),
            )
        }

        var fontSize by mutableStateOf(16.sp)
        var firstLoad: AnnotatedString? = null
        var scrolledAway = false
        lateinit var listState: LazyListState
        lateinit var scope: CoroutineScope
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            val layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            scope = rememberCoroutineScope()
            val loaded = state.visibleBlocks.firstOrNull()?.text
            if (firstLoad == null) {
                firstLoad = loaded
            } else if (loaded != null && loaded !== firstLoad && !scrolledAway) {
                scrolledAway = true
                listState.requestScrollToItem(1)
            }
            LaunchedEffect(layoutState) { layoutState.keepReadingPosition(listState, leadingItemCount = 0) }
            LazyColumn(state = listState, modifier = Modifier.width(200.dp).height(200.dp)) {
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()

        val lineTop = ceil(textLayout(firstText).getLineTop(10)).toInt()
        composeTestRule.runOnIdle { scope.launch { listState.scrollToItem(0, lineTop) } }
        composeTestRule.waitForIdle()

        fontSize = 18.sp
        composeTestRule.waitForIdle()
        assertEquals(1, listState.firstVisibleItemIndex)

        composeTestRule.runOnIdle { scope.launch { listState.scrollToItem(0) } }
        composeTestRule.waitForIdle()

        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun `a drag held as a restyle lands does not stop the next restyle keeping the reader's line`() {
        val blockText = (1..60).joinToString("\n") { "Verse $it" }
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers { listOf(annotatedBlock(blockText, referenceAnnotation = "1:GEN:1:1")) }

        var fontSize by mutableStateOf(16.sp)
        lateinit var listState: LazyListState
        lateinit var scope: CoroutineScope
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = fontSize))
            val layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            scope = rememberCoroutineScope()
            LaunchedEffect(layoutState) { layoutState.keepReadingPosition(listState, leadingItemCount = 0) }
            LazyColumn(state = listState, modifier = Modifier.width(200.dp).height(200.dp)) {
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()

        val marginTop = with(composeTestRule.density) { 8.dp.roundToPx() }

        fun lineAtTop(): Int {
            val layout = textLayout(blockText)
            return layout.getLineStart(
                layout.getLineForVerticalPosition((listState.firstVisibleItemScrollOffset - marginTop).toFloat()),
            )
        }

        val drag = CompletableDeferred<Unit>()
        composeTestRule.runOnIdle { scope.launch { listState.scroll(MutatePriority.UserInput) { drag.await() } } }
        fontSize = 18.sp
        composeTestRule.waitForIdle()
        drag.complete(Unit)
        composeTestRule.waitForIdle()

        val lineTop = ceil(marginTop + textLayout(blockText).getLineTop(10)).toInt()
        composeTestRule.runOnIdle { scope.launch { listState.scrollToItem(0, lineTop) } }
        composeTestRule.waitForIdle()
        val readingFrom = lineAtTop()

        fontSize = 24.sp
        composeTestRule.waitForIdle()

        assertEquals(readingFrom, lineAtTop())
    }

    // endregion

    // region Verse Tap Non-Annotated

    @Test
    fun `tapping non-annotated area does not invoke onVerseTap`() {
        var tappedReference: BibleReference? = null
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(annotatedBlock("Plain text without annotations"))

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onVerseTap = { ref, _ -> tappedReference = ref },
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Plain text without annotations").performClick()
        composeTestRule.waitForIdle()

        assertNull(tappedReference)
    }

    // endregion

    // region Footnote Tap

    @Test
    fun `tapping footnote marker invokes onFootnoteTap with matching footnotes`() {
        var tappedFootnotes: List<AnnotatedString>? = null
        var tappedReference: BibleReference? = null
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val footnoteText =
            buildAnnotatedString {
                append("This is a footnote")
                addStringAnnotation(
                    tag = BibleReferenceAttribute.NAME,
                    annotation = "1:GEN:1:1",
                    start = 0,
                    end = 18,
                )
            }

        val block =
            annotatedBlock(
                text = "※",
                referenceAnnotation = "1:GEN:1:1",
                footnoteMarkerRange = 0..0,
                footnotes = listOf(footnoteText),
            )
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(block)

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                onFootnoteTap = { ref, footnotes ->
                    tappedReference = ref
                    tappedFootnotes = footnotes
                },
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("※").performTouchInput { click(centerLeft) }
        composeTestRule.waitForIdle()

        assertTrue(tappedReference != null)
        assertEquals(1, tappedReference.versionId)
        assertEquals("GEN", tappedReference.bookUSFM)
        assertEquals(1, tappedReference.chapter)
        assertEquals(1, tappedReference.verseStart)
        assertTrue(tappedFootnotes != null)
        assertEquals(1, tappedFootnotes.size)
        assertEquals("This is a footnote", tappedFootnotes.first().text)
    }

    // endregion

    // region Block Margins

    @Test
    fun `first block has zero top margin and subsequent blocks use marginTop`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(
                annotatedBlock("First block", marginTop = 0.dp),
                annotatedBlock("Second block", marginTop = 24.dp),
            )

        composeTestRule.setContent {
            BibleText(reference = testReference)
        }
        composeTestRule.waitForIdle()

        val firstBounds = composeTestRule.onNodeWithText("First block").getBoundsInRoot()
        val secondBounds = composeTestRule.onNodeWithText("Second block").getBoundsInRoot()
        assertTrue(secondBounds.top > firstBounds.bottom)
    }

    // endregion

    // region Block Indents

    @Test
    fun `head indent stays fixed while first line indent scales with font size`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(annotatedBlock("Indented block", firstLineHeadIndent = 1, headIndent = 2))

        var fontSize by mutableStateOf(16.sp)
        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                textOptions = BibleTextOptions(fontSize = fontSize),
            )
        }
        composeTestRule.waitForIdle()

        val smallLeft = composeTestRule.onNodeWithText("Indented block").getBoundsInRoot().left
        val smallIndent = composeTestRule.onNodeWithText("Indented block").firstLineIndentPx()

        fontSize = 32.sp
        composeTestRule.waitForIdle()

        val largeLeft = composeTestRule.onNodeWithText("Indented block").getBoundsInRoot().left
        val largeIndent = composeTestRule.onNodeWithText("Indented block").firstLineIndentPx()

        // headIndent is applied as 8dp per unit, so doubling the font size leaves the block where it was.
        assertEquals(smallLeft, largeLeft)
        // firstLineHeadIndent is sized in sp, so it doubles with the font size.
        assertTrue(smallIndent > 0f)
        assertEquals(smallIndent * 2, largeIndent, absoluteTolerance = 1f)
    }

    // endregion

    // region Paragraph Spacing Defaults

    @Test
    fun `blocks are separated by the default line spacing`() {
        val fontSize = 20.sp
        val expectedSpacing = (fontSize.value * 0.4f).dp
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(
                annotatedBlock("Block A", marginTop = 0.dp),
                annotatedBlock("Block B", marginTop = 0.dp),
            )

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                textOptions = BibleTextOptions(fontSize = fontSize),
            )
        }
        composeTestRule.waitForIdle()

        val firstBounds = composeTestRule.onNodeWithText("Block A").getBoundsInRoot()
        val secondBounds = composeTestRule.onNodeWithText("Block B").getBoundsInRoot()
        val gap = secondBounds.top - firstBounds.bottom
        val tolerance = 1.dp
        assertTrue(gap >= expectedSpacing - tolerance && gap <= expectedSpacing + tolerance)
    }

    // endregion

    // region Selection Underlines

    @Test
    fun `selected verses render on text blocks`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(annotatedBlock("Genesis verse", referenceAnnotation = "1:GEN:1:1"))

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                selectedVerses = setOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)),
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Genesis verse").assertIsDisplayed()
    }

    @Test
    fun `selected verses render on table cells`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val cellText =
            buildAnnotatedString {
                append("Selah")
                addStringAnnotation(
                    tag = BibleReferenceAttribute.NAME,
                    annotation = "1:GEN:1:1",
                    start = 0,
                    end = 5,
                )
            }
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    text = AnnotatedString(""),
                    chapter = 1,
                    rows = listOf(listOf(cellText)),
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 8.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = emptyList(),
                ),
            )

        composeTestRule.setContent {
            BibleText(
                reference = testReference,
                selectedVerses = setOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)),
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Selah").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a right-to-left selection ending at a wrap is underlined on its start, middle and end lines only`() {
        lateinit var layout: TextLayoutResult
        composeTestRule.setContent {
            ProvideVersionDirection(isRightToLeft = true) {
                Text(
                    text = "בראשית ברא אלהים את השמים ואת הארץ והארץ היתה תהו ובהו וחשך על פני תהום",
                    modifier = Modifier.width(120.dp),
                    onTextLayout = { layout = it },
                )
            }
        }
        composeTestRule.waitForIdle()
        assertTrue(layout.lineCount > 3)
        val range = 2 until layout.getLineEnd(2)

        val rects = layout.rangeLineRects(range)

        assertEquals(3, rects.size)
        assertEquals(layout.getHorizontalPosition(range.first, true), rects[0].right, 0.5f)
        assertEquals(layout.getLineLeft(0), rects[0].left, 0.5f)
        assertEquals(layout.getLineLeft(1), rects[1].left, 0.5f)
        assertEquals(layout.getLineRight(1), rects[1].right, 0.5f)
        assertEquals(layout.getLineRight(2), rects[2].right, 0.5f)
        assertEquals(layout.getBoundingBox(range.last).left, rects[2].left, 0.5f)
        assertEquals(layout.getLineBottom(2), rects[2].bottom, 0.5f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a selection ending in opposite-direction text is underlined under every selected glyph`() {
        val opening = "Light. "
        val mixed = "ab אבג"
        lateinit var layout: TextLayoutResult
        composeTestRule.setContent { Text(text = opening + mixed + " Amen.", onTextLayout = { layout = it }) }
        composeTestRule.waitForIdle()
        val range = opening.length until opening.length + mixed.length
        val glyphs = layout.getPathForRange(range.first, range.last + 1).getBounds()
        assertTrue(glyphs.right > layout.getBoundingBox(range.last).right)

        val rects = layout.rangeLineRects(range)

        assertEquals(1, rects.size)
        assertEquals(glyphs.left, rects[0].left, 0.5f)
        assertEquals(glyphs.right, rects[0].right, 0.5f)
    }

    // endregion

    // region Verse Focus

    private val comingSoon = "Behold, I am coming soon! "
    private val alphaAndOmega = "I am the Alpha and the Omega."

    /** Revelation 22:12-13, which the platform renders as the one paragraph the reported bug was seen in. */
    private fun twoVerseBlock(): AnnotatedString =
        referenceAnnotatedString(
            comingSoon + alphaAndOmega,
            listOf(
                Triple("1:REV:22:12", 0, comingSoon.length),
                Triple("1:REV:22:13", comingSoon.length, comingSoon.length + alphaAndOmega.length),
            ),
        )

    @Test
    fun `focus covers only its own verse when a block holds more than one`() {
        val text = twoVerseBlock()
        val focused = BibleReference(versionId = 1, bookUSFM = "REV", chapter = 22, verse = 13)

        assertEquals(
            listOf(comingSoon.length until comingSoon.length + alphaAndOmega.length),
            text.focusedCharacterRanges(focused),
        )
    }

    @Test
    fun `dimming repaints the rest of the block and leaves the focused verse alone`() {
        val text = twoVerseBlock()
        val focused = BibleReference(versionId = 1, bookUSFM = "REV", chapter = 22, verse = 13)

        val dimmed = text.dimmedOutside(text.focusedCharacterRanges(focused), Color.Red)

        assertEquals(
            listOf(AnnotatedString.Range(SpanStyle(color = Color.Red), 0, comingSoon.length)),
            dimmed.spanStyles,
        )
    }

    @Test
    fun `dimming keeps the annotations a tap is routed by`() {
        val text = twoVerseBlock()
        val focused = BibleReference(versionId = 1, bookUSFM = "REV", chapter = 22, verse = 13)

        val dimmed = text.dimmedOutside(text.focusedCharacterRanges(focused), Color.Red)

        assertEquals(
            text.getStringAnnotations(tag = BibleReferenceAttribute.NAME, start = 0, end = text.length),
            dimmed.getStringAnnotations(tag = BibleReferenceAttribute.NAME, start = 0, end = dimmed.length),
        )
    }

    @Test
    fun `a block holding nothing in focus is dimmed end to end`() {
        val text = twoVerseBlock()
        val elsewhere = BibleReference(versionId = 1, bookUSFM = "REV", chapter = 22, verse = 20)

        val dimmed = text.dimmedOutside(text.focusedCharacterRanges(elsewhere), Color.Red)

        assertEquals(
            listOf(AnnotatedString.Range(SpanStyle(color = Color.Red), 0, text.length)),
            dimmed.spanStyles,
        )
    }

    // endregion

    // region Verse Bounds

    private val longVerse = "In the beginning God created the heaven and the earth, and all that is in them. "
    private val shortVerse = "Light. "
    private val lastVerse = "And the earth was without form, and void; and darkness was upon the face of the deep."
    private val blockText = longVerse + shortVerse + lastVerse

    private fun verse(number: Int) = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = number)

    /** A one-line opening block, then a block of [verses] numbered from 1, which sits below a 24dp top margin. */
    private fun setContentWithBlock(
        verses: List<String> = listOf(longVerse, shortVerse, lastVerse),
        height: Dp = 2000.dp,
        headIndent: Int = 0,
        version: BibleVersion = ltrVersion,
        reference: () -> BibleReference = { chapterReference },
    ): BibleTextLayoutState {
        val text = verses.joinToString("")
        val ends = verses.runningReduce { acc, verse -> acc + verse }.map { it.length }
        val annotations = verses.indices.map { Triple("1:GEN:1:${it + 1}", ends[it] - verses[it].length, ends[it]) }
        coEvery { mockVersionRepository.version(any()) } returns version
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            if (arg<BibleReference>(1) != chapterReference) return@coAnswers listOf(annotatedBlock("Other chapter"))
            listOf(
                annotatedBlock("Opening", marginTop = 0.dp),
                annotatedBlock("", marginTop = 24.dp, headIndent = headIndent).modified(
                    text = referenceAnnotatedString(text, annotations),
                ),
            )
        }

        lateinit var layoutState: BibleTextLayoutState
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val state = rememberBibleTextBlocksState(reference = reference())
                layoutState = rememberBibleTextLayoutState(state)
                LazyColumn(modifier = Modifier.width(200.dp).height(height)) {
                    bibleTextBlocks(state = state, layoutState = layoutState)
                }
            }
        }
        composeTestRule.waitForIdle()
        return layoutState
    }

    private fun textLayout(text: String): TextLayoutResult {
        val layoutResults = mutableListOf<TextLayoutResult>()
        composeTestRule
            .onNodeWithText(text)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layoutResults)
        return layoutResults.first()
    }

    @Test
    fun `a verse is bounded by its lines, offset by where its block sits in the item`() {
        val layoutState = setContentWithBlock()
        val layout = textLayout(blockText)
        val line = layout.getLineForOffset(longVerse.length)
        val marginTop = with(composeTestRule.density) { 24.dp.toPx() }

        val bounds = layoutState.verseBounds(verse(2))

        assertEquals(marginTop + layout.getLineTop(line), bounds?.top)
        assertEquals(marginTop + layout.getLineBottom(line), bounds?.bottom)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a verse that wraps spans the block's full width, from its first line's top to its last line's bottom`() {
        val layoutState = setContentWithBlock()
        val layout = textLayout(blockText)
        val firstLine = layout.getLineForOffset(0)
        val lastLine = layout.getLineForOffset(longVerse.length - 1)
        assertTrue(lastLine > firstLine, "the verse under test does not wrap")
        val marginTop = with(composeTestRule.density) { 24.dp.toPx() }

        val bounds = layoutState.verseBounds(verse(1))

        assertEquals(
            Rect(
                left = 0f,
                top = marginTop + layout.getLineTop(firstLine),
                right = layout.size.width.toFloat(),
                bottom = marginTop + layout.getLineBottom(lastLine),
            ),
            bounds,
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a mixed-direction verse on one line is bounded by its whole range, not just its first and last characters`() {
        val opening = "Light. "
        val mixed = "ab \u05D0\u05D1\u05D2"
        val layoutState = setContentWithBlock(verses = listOf(opening, mixed, " Amen."))
        val layout = textLayout(opening + mixed + " Amen.")
        val start = opening.length
        val end = start + mixed.length
        assertEquals(layout.getLineForOffset(start), layout.getLineForOffset(end - 1))
        val path = layout.getPathForRange(start, end).getBounds()
        val endpointsRight = maxOf(layout.getBoundingBox(start).right, layout.getBoundingBox(end - 1).right)
        assertTrue(path.right > endpointsRight, "the range's path is no wider than its first and last characters")

        val bounds = layoutState.verseBounds(verse(2))

        assertEquals(path.left, bounds?.left)
        assertEquals(path.right, bounds?.right)
    }

    @Test
    fun `a verse whose block is not composed has no bounds`() {
        val layoutState = setContentWithBlock(height = 1.dp)

        assertNull(layoutState.verseBounds(verse(2)))
    }

    @Test
    fun `an indented block's bounds start after the indent left to right`() {
        val layoutState = setContentWithBlock(headIndent = 2)
        val indent = with(composeTestRule.density) { 16.dp.toPx() }

        assertEquals(indent, layoutState.verseBounds(verse(1))?.left)
    }

    @Test
    fun `an indented block's bounds start at the edge for a right-to-left version`() {
        val layoutState = setContentWithBlock(headIndent = 2, version = rtlVersion)

        assertEquals(0f, layoutState.verseBounds(verse(1))?.left)
    }

    @Test
    fun `changing chapter forgets the bounds of the chapter left`() {
        var reference by mutableStateOf(chapterReference)
        val layoutState = setContentWithBlock(reference = { reference })
        assertNotNull(layoutState.verseBounds(verse(2)))

        reference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 2)
        composeTestRule.waitForIdle()

        assertNull(layoutState.verseBounds(verse(2)))
    }

    /** A 50dp header item, then thirty filler blocks too tall to fit on screen together, [target], and thirty more. */
    private fun setContentForScrolling(
        target: BibleTextBlock,
    ): Triple<BibleTextLayoutState, LazyListState, CoroutineScope> {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns (1..30).map { annotatedBlock("Filler $it") } + target + (31..60).map { annotatedBlock("Filler $it") }

        lateinit var layoutState: BibleTextLayoutState
        lateinit var listState: LazyListState
        lateinit var scope: CoroutineScope
        composeTestRule.setContent {
            val state = rememberBibleTextBlocksState(reference = chapterReference)
            layoutState = rememberBibleTextLayoutState(state)
            listState = rememberLazyListState()
            scope = rememberCoroutineScope()
            LazyColumn(state = listState, modifier = Modifier.width(200.dp).height(200.dp)) {
                item { Spacer(Modifier.height(50.dp)) }
                bibleTextBlocks(state = state, layoutState = layoutState)
            }
        }
        composeTestRule.waitForIdle()
        return Triple(layoutState, listState, scope)
    }

    private fun scrollToVerse(
        layoutState: BibleTextLayoutState,
        listState: LazyListState,
        scope: CoroutineScope,
        reference: BibleReference,
    ): Boolean? {
        var found: Boolean? = null
        composeTestRule.runOnIdle {
            scope.launch { found = layoutState.scrollToVerse(listState, reference, leadingItemCount = 1) }
        }
        composeTestRule.waitForIdle()
        return found
    }

    @Test
    fun `scrolling to a verse in a block not yet composed puts the first pixel of its line at the top`() {
        val lines = (1..40).map { "Line $it\n" }
        val text = lines.joinToString("")
        val ends = lines.runningReduce { acc, line -> acc + line }.map { it.length }
        val annotations = lines.indices.map { Triple("1:GEN:1:${it + 1}", ends[it] - lines[it].length, ends[it]) }
        val block =
            annotatedBlock(
                "",
                marginTop = 12.375.dp,
            ).modified(text = referenceAnnotatedString(text, annotations))
        val (layoutState, listState, scope) = setContentForScrolling(block)
        assertTrue(listState.layoutInfo.visibleItemsInfo.none { it.index == 31 })

        val found = scrollToVerse(layoutState, listState, scope, verse(20))

        val marginTop = with(composeTestRule.density) { 12.375.dp.roundToPx() }
        assertEquals(true, found)
        assertEquals(31, listState.firstVisibleItemIndex)
        assertEquals(ceil(marginTop + textLayout(text).getLineTop(19)).toInt(), listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun `scrolling to a verse in a table block puts the top of the block at the top`() {
        val cell =
            referenceAnnotatedString("Selah", listOf(Triple("1:GEN:1:3", 0, 5)))
        val tableBlock = annotatedBlock("").modified(rows = listOf(listOf(cell)))
        val (layoutState, listState, scope) = setContentForScrolling(tableBlock)

        val found = scrollToVerse(layoutState, listState, scope, verse(3))

        assertEquals(true, found)
        assertEquals(31, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun `scrolling to a verse the chapter renders no block for reports it missing and leaves the list alone`() {
        val (layoutState, listState, scope) =
            setContentForScrolling(annotatedBlock("Last", referenceAnnotation = "1:GEN:1:1"))

        val found = scrollToVerse(layoutState, listState, scope, verse(99))

        assertEquals(false, found)
        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
    }

    // endregion

    // region Highlight Backgrounds

    private fun referenceAnnotatedString(
        text: String,
        annotations: List<Triple<String, Int, Int>>,
    ): AnnotatedString =
        buildAnnotatedString {
            append(text)
            annotations.forEach { (annotation, start, end) ->
                addStringAnnotation(
                    tag = BibleReferenceAttribute.NAME,
                    annotation = annotation,
                    start = start,
                    end = end,
                )
            }
        }

    @Test
    fun `highlightedCharacterRanges returns empty when no highlights provided`() {
        val text = referenceAnnotatedString("Genesis", listOf(Triple("1:GEN:1:1", 0, 7)))

        assertTrue(text.highlightedCharacterRanges(emptyMap()).isEmpty())
    }

    @Test
    fun `highlightedCharacterRanges pairs a matching verse with its color`() {
        val text = referenceAnnotatedString("Genesis", listOf(Triple("1:GEN:1:1", 0, 7)))
        val color = Color.Yellow

        val ranges =
            text.highlightedCharacterRanges(
                mapOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1) to color),
            )

        assertEquals(1, ranges.size)
        assertEquals(0 until 7, ranges.first().first)
        assertEquals(color, ranges.first().second)
    }

    @Test
    fun `highlightedCharacterRanges ignores verses without a matching highlight`() {
        val text = referenceAnnotatedString("Genesis", listOf(Triple("1:GEN:1:1", 0, 7)))

        val ranges =
            text.highlightedCharacterRanges(
                mapOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2) to Color.Yellow),
            )

        assertTrue(ranges.isEmpty())
    }

    @Test
    fun `highlightedCharacterRanges merges adjacent annotations of the same verse into one range`() {
        val text =
            referenceAnnotatedString(
                "Genesis verse",
                listOf(Triple("1:GEN:1:1", 0, 7), Triple("1:GEN:1:1", 8, 13)),
            )

        val ranges =
            text.highlightedCharacterRanges(
                mapOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1) to Color.Green),
            )

        assertEquals(1, ranges.size)
        assertEquals(0 until 13, ranges.first().first)
    }

    @Test
    fun `highlightedCharacterRanges keeps a distinct color per verse`() {
        val text =
            referenceAnnotatedString(
                "OneTwo",
                listOf(Triple("1:GEN:1:1", 0, 3), Triple("1:GEN:1:2", 3, 6)),
            )

        val ranges =
            text.highlightedCharacterRanges(
                mapOf(
                    BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1) to Color.Red,
                    BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2) to Color.Blue,
                ),
            )

        assertEquals(2, ranges.size)
        assertEquals(Color.Red, ranges.first { it.first == 0 until 3 }.second)
        assertEquals(Color.Blue, ranges.first { it.first == 3 until 6 }.second)
    }

    @Test
    fun `resolvedWordsOfChristColor falls back to the light theme color when wocColor is unspecified`() {
        assertEquals(
            Color(0xFF94000C),
            BibleTextOptions().resolvedWordsOfChristColor(PureWhite),
        )
    }

    @Test
    fun `resolvedWordsOfChristColor falls back to the dark theme color when wocColor is unspecified`() {
        assertEquals(
            Color(0xFFE4BFC2),
            BibleTextOptions().resolvedWordsOfChristColor(Charcoal),
        )
    }

    @Test
    fun `resolvedWordsOfChristColor keeps an explicit wocColor on either theme`() {
        val options = BibleTextOptions(wocColor = Color.Red)

        assertEquals(Color.Red, options.resolvedWordsOfChristColor(PureWhite))
        assertEquals(Color.Red, options.resolvedWordsOfChristColor(Charcoal))
    }

    private fun cachedHighlight(
        verse: Int,
        hexColor: String,
    ) = BibleHighlight(
        bibleReference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = verse),
        hexColor = hexColor,
    )

    @Test
    fun `highlightColorsForReference leaves highlights unmixed on a light theme`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights = listOf(cachedHighlight(verse = 1, hexColor = "#ffec5b")),
                reference = chapterReference,
                readerColorScheme = PureWhite,
            )

        assertEquals(Color(0xFFFFEC5B), colors.values.single())
    }

    @Test
    fun `highlightColorsForReference mixes highlights into the background on a dark theme`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights = listOf(cachedHighlight(verse = 1, hexColor = "#ffec5b")),
                reference = chapterReference,
                readerColorScheme = Charcoal,
            )

        val mixed = colors.values.single()
        assertEquals(1f, mixed.alpha)
        assertEquals((255f * 0.2f + 43f * 0.8f) / 255f, mixed.red, absoluteTolerance = 0.005f)
        assertEquals((236f * 0.2f + 48f * 0.8f) / 255f, mixed.green, absoluteTolerance = 0.005f)
        assertEquals((91f * 0.2f + 49f * 0.8f) / 255f, mixed.blue, absoluteTolerance = 0.005f)
    }

    @Test
    fun `highlightColorsForReference lets more of the highlight through on the black theme`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights = listOf(cachedHighlight(verse = 1, hexColor = "#ffec5b")),
                reference = chapterReference,
                readerColorScheme = TrueBlack,
            )

        val mixed = colors.values.single()
        assertEquals((255f * 0.25f + 18f * 0.75f) / 255f, mixed.red, absoluteTolerance = 0.005f)
        assertEquals((236f * 0.25f + 18f * 0.75f) / 255f, mixed.green, absoluteTolerance = 0.005f)
        assertEquals((91f * 0.25f + 18f * 0.75f) / 255f, mixed.blue, absoluteTolerance = 0.005f)
    }

    @Test
    fun `highlightColorsForReference mixes colors that are not in the default palette`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights = listOf(cachedHighlight(verse = 1, hexColor = "#3366ff")),
                reference = chapterReference,
                readerColorScheme = Charcoal,
            )

        val mixed = colors.values.single()
        assertEquals((51f * 0.2f + 43f * 0.8f) / 255f, mixed.red, absoluteTolerance = 0.005f)
        assertEquals((102f * 0.2f + 48f * 0.8f) / 255f, mixed.green, absoluteTolerance = 0.005f)
        assertEquals((255f * 0.2f + 49f * 0.8f) / 255f, mixed.blue, absoluteTolerance = 0.005f)
    }

    @Test
    fun `highlightColorsForReference drops the alpha of an eight digit color on a light theme`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights = listOf(cachedHighlight(verse = 1, hexColor = "#80ff0000")),
                reference = chapterReference,
                readerColorScheme = PureWhite,
            )

        assertEquals(Color(0xFFFF0000), colors.values.single())
    }

    @Test
    fun `highlightColorsForReference mixes an eight digit color at the full ratio on a dark theme`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights = listOf(cachedHighlight(verse = 1, hexColor = "#80ff0000")),
                reference = chapterReference,
                readerColorScheme = Charcoal,
            )

        val mixed = colors.values.single()
        assertEquals(1f, mixed.alpha)
        assertEquals((255f * 0.2f + 43f * 0.8f) / 255f, mixed.red, absoluteTolerance = 0.005f)
        assertEquals((0f * 0.2f + 48f * 0.8f) / 255f, mixed.green, absoluteTolerance = 0.005f)
        assertEquals((0f * 0.2f + 49f * 0.8f) / 255f, mixed.blue, absoluteTolerance = 0.005f)
    }

    @Test
    fun `highlightColorsForReference mixes each verse independently and keeps them distinguishable`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights =
                    listOf(
                        cachedHighlight(verse = 1, hexColor = "#ffec5b"),
                        cachedHighlight(verse = 2, hexColor = "#b4ffc1"),
                    ),
                reference = chapterReference,
                readerColorScheme = Charcoal,
            )

        assertEquals(2, colors.size)
        assertTrue(colors.values.all { it.alpha == 1f })
        assertEquals(2, colors.values.toSet().size)
    }

    @Test
    fun `highlightColorsForReference draws the first of two highlights on the same verse`() {
        val colors =
            highlightColorsForReference(
                cachedHighlights =
                    listOf(
                        cachedHighlight(verse = 1, hexColor = "#ffec5b"),
                        cachedHighlight(verse = 1, hexColor = "#b4ffc1"),
                    ),
                reference = chapterReference,
                readerColorScheme = PureWhite,
            )

        assertEquals(Color(0xFFFFEC5B), colors.values.single())
    }

    @Test
    fun `highlighted verses render on text blocks`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(annotatedBlock("Genesis verse", referenceAnnotation = "1:GEN:1:1"))

        highlightsRepository.seedCachedHighlights(
            listOf(
                BibleHighlight(
                    bibleReference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
                    hexColor = "#FFFF00",
                ),
            ),
        )

        composeTestRule.setContent {
            BibleText(reference = testReference)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Genesis verse").assertIsDisplayed()
    }

    @Test
    fun `highlighted verses render on table cells`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion

        val cellText =
            buildAnnotatedString {
                append("Selah")
                addStringAnnotation(
                    tag = BibleReferenceAttribute.NAME,
                    annotation = "1:GEN:1:1",
                    start = 0,
                    end = 5,
                )
            }
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            listOf(
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    text = AnnotatedString(""),
                    chapter = 1,
                    rows = listOf(listOf(cellText)),
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 8.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = emptyList(),
                ),
            )

        highlightsRepository.seedCachedHighlights(
            listOf(
                BibleHighlight(
                    bibleReference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
                    hexColor = "#FFFF00",
                ),
            ),
        )

        composeTestRule.setContent {
            BibleText(reference = testReference)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Selah").assertIsDisplayed()
    }

    @Test
    fun `highlightLineSpan on a single ltr line spans between the two carets`() {
        val span =
            highlightLineSpan(
                isRtl = false,
                isStartLine = true,
                isEndLine = true,
                startCaretX = 50f,
                endCaretX = 300f,
                lineLeft = 0f,
                lineRight = 400f,
            )

        assertEquals(50f to 300f, span)
    }

    @Test
    fun `highlightLineSpan on a single rtl line keeps left less than right despite inverted carets`() {
        val span =
            highlightLineSpan(
                isRtl = true,
                isStartLine = true,
                isEndLine = true,
                startCaretX = 300f,
                endCaretX = 50f,
                lineLeft = 0f,
                lineRight = 400f,
            )

        assertEquals(50f to 300f, span)
    }

    @Test
    fun `highlightLineSpan fills from the start caret to the trailing text edge on an ltr start line`() {
        val span =
            highlightLineSpan(
                isRtl = false,
                isStartLine = true,
                isEndLine = false,
                startCaretX = 50f,
                endCaretX = 0f,
                lineLeft = 0f,
                lineRight = 350f,
            )

        assertEquals(50f to 350f, span)
    }

    @Test
    fun `highlightLineSpan fills from the leading text edge to the start caret on an rtl start line`() {
        val span =
            highlightLineSpan(
                isRtl = true,
                isStartLine = true,
                isEndLine = false,
                startCaretX = 300f,
                endCaretX = 0f,
                lineLeft = 50f,
                lineRight = 400f,
            )

        assertEquals(50f to 300f, span)
    }

    @Test
    fun `highlightLineSpan fills from the end caret to the trailing text edge on an rtl end line`() {
        val span =
            highlightLineSpan(
                isRtl = true,
                isStartLine = false,
                isEndLine = true,
                startCaretX = 0f,
                endCaretX = 50f,
                lineLeft = 50f,
                lineRight = 350f,
            )

        assertEquals(50f to 350f, span)
    }

    @Test
    fun `highlightLineSpan fills the text width on an interior wrapped line regardless of direction`() {
        val ltr =
            highlightLineSpan(
                isRtl = false,
                isStartLine = false,
                isEndLine = false,
                startCaretX = 0f,
                endCaretX = 0f,
                lineLeft = 20f,
                lineRight = 380f,
            )
        val rtl =
            highlightLineSpan(
                isRtl = true,
                isStartLine = false,
                isEndLine = false,
                startCaretX = 0f,
                endCaretX = 0f,
                lineLeft = 20f,
                lineRight = 380f,
            )

        assertEquals(20f to 380f, ltr)
        assertEquals(20f to 380f, rtl)
    }

    // endregion

    // region Text Color

    @Test
    fun `renders in the theme's content color when no text color is set`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("In the beginning"))

        composeTestRule.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.Magenta) {
                BibleText(reference = testReference)
            }
        }
        composeTestRule.waitForIdle()

        coVerify {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), Color.Magenta, any(), any())
        }
    }

    @Test
    fun `renders in the inherited text style's color over the content color when no text color is set`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("In the beginning"))

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalContentColor provides Color.Magenta,
                LocalTextStyle provides TextStyle(color = Color.Cyan),
            ) {
                BibleText(reference = testReference)
            }
        }
        composeTestRule.waitForIdle()

        coVerify {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), Color.Cyan, any(), any())
        }
    }

    // endregion

    // region Verse Indicators

    private val indicatorVerses = listOf("In the beginning God created the heaven and the earth. ", "Light. ", "Amen.")

    /** Verses numbered from 1, each led by a verse label the way the renderer writes one: a space, digits, a nbsp. */
    private fun labeledVerses(
        verses: List<String> = indicatorVerses,
        footnoteAfterVerse: Int? = null,
    ): AnnotatedString =
        buildAnnotatedString {
            verses.forEachIndexed { index, verse ->
                val number = index + 1
                val start = length
                val label = (if (index == 0) "" else " ") + "$number\u00A0"
                append(label)
                addStringAnnotation(BibleTextCategoryAttribute.NAME, BibleTextCategory.VERSE_LABEL.name, start, length)
                append(verse)
                if (footnoteAfterVerse == number) {
                    val markerStart = length
                    append("※")
                    addStringAnnotation(
                        BibleTextCategoryAttribute.NAME,
                        BibleTextCategory.FOOTNOTE_MARKER.name,
                        markerStart,
                        length,
                    )
                }
                addStringAnnotation(BibleReferenceAttribute.NAME, "1:GEN:1:$number", start, length)
            }
        }

    private fun setIndicatorContent(
        text: AnnotatedString = labeledVerses(),
        width: Dp = 400.dp,
        footnotes: List<AnnotatedString> = emptyList(),
        style: (BibleReference) -> BibleVerseIndicatorStyle? = { BibleVerseIndicatorStyle(Color.Blue) },
        onVerseTap: (BibleReference) -> Unit = {},
        onFootnoteTap: (BibleReference) -> Unit = {},
        onVerseIndicatorTap: ((BibleReference) -> Unit)? = {},
        version: BibleVersion = ltrVersion,
    ) {
        coEvery { mockVersionRepository.version(any()) } returns version
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("", marginTop = 0.dp, footnotes = footnotes).modified(text = text))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                androidx.compose.foundation.layout.Box(modifier = Modifier.width(width)) {
                    BibleText(
                        reference = chapterReference,
                        onVerseTap = { reference, _ -> onVerseTap(reference) },
                        onFootnoteTap = { reference, _ -> onFootnoteTap(reference) },
                        verseIndicatorStyle = style,
                        onVerseIndicatorTap = onVerseIndicatorTap,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `markers follow state the style callback reads while the callback stays the same`() {
        var markedVerses by mutableStateOf(emptySet<BibleReference>())
        val style: (BibleReference) -> BibleVerseIndicatorStyle? = { reference ->
            BibleVerseIndicatorStyle(Color.Blue).takeIf { reference in markedVerses }
        }
        val indicatorTaps = mutableListOf<BibleReference>()
        setIndicatorContent(style = style, onVerseIndicatorTap = { indicatorTaps += it })
        composeTestRule.onNodeWithContentDescription("2").assertDoesNotExist()

        markedVerses = setOf(verse(2))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("2").performClick()

        assertEquals(listOf(verse(2)), indicatorTaps)
    }

    @Test
    fun `a trailing lambda still receives the loaded blocks`() {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("Light."))
        var receivedBlocks: List<BibleTextBlock>? = null

        composeTestRule.setContent {
            BibleText(reference = testReference) { receivedBlocks = it }
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf("Light."), receivedBlocks?.map { it.text.text })
    }

    @Test
    fun `indicator tap targets do not make a short paragraph taller`() {
        var onVerseIndicatorTap by mutableStateOf<((BibleReference) -> Unit)?>(null)
        val indicatorTaps = mutableListOf<BibleReference>()
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(annotatedBlock("", marginTop = 0.dp).modified(text = labeledVerses(listOf("Light."))))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                androidx.compose.foundation.layout.Column(modifier = Modifier.width(400.dp)) {
                    BibleText(
                        reference = chapterReference,
                        verseIndicatorStyle = { BibleVerseIndicatorStyle(Color.Blue) },
                        onVerseIndicatorTap = onVerseIndicatorTap,
                    )
                    Text("After")
                }
            }
        }
        composeTestRule.waitForIdle()
        val topWithoutTargets = composeTestRule.onNodeWithText("After").getBoundsInRoot().top

        onVerseIndicatorTap = { indicatorTaps += it }
        composeTestRule.waitForIdle()
        val topWithTargets = composeTestRule.onNodeWithText("After").getBoundsInRoot().top
        composeTestRule.onNodeWithContentDescription("1").performClick()

        assertTrue(topWithoutTargets < 48.dp)
        assertEquals(topWithoutTargets, topWithTargets)
        assertEquals(listOf(verse(1)), indicatorTaps)
    }

    @Test
    fun `verse indicators cover only the digits of the verses the style marks`() {
        val text = labeledVerses()

        val indicators = text.verseIndicators { if (it.verseStart == 2) BibleVerseIndicatorStyle(Color.Blue) else null }

        assertEquals(1, indicators.size)
        assertEquals(verse(2), indicators.single().reference)
        assertEquals("2", text.text.substring(indicators.single().range))
    }

    @Test
    fun `a verse with an alternate number is marked once, on its own number`() {
        val text =
            buildAnnotatedString {
                listOf("2\u00A0", " 7\u00A0").forEach { label ->
                    val start = length
                    append(label)
                    addStringAnnotation(
                        BibleTextCategoryAttribute.NAME,
                        BibleTextCategory.VERSE_LABEL.name,
                        start,
                        length,
                    )
                }
                append("Light.")
                addStringAnnotation(BibleReferenceAttribute.NAME, "1:GEN:1:2", 0, length)
            }

        val indicators = text.verseIndicators { BibleVerseIndicatorStyle(Color.Blue) }

        assertEquals(listOf(verse(2)), indicators.map { it.reference })
        assertEquals("2", text.text.substring(indicators.single().range))
    }

    @Test
    fun `indicators pad their number with a space on each side and keep its verse's annotations`() {
        val text = labeledVerses()

        val numbers = text.verseIndicators { if (it.verseStart == 2) BibleVerseIndicatorStyle(Color.Blue) else null }
        val (padded, indicators) = text.withVerseIndicators(numbers)

        val indicator = indicators.single()
        assertEquals("\u00A02\u00A0", padded.text.substring(indicator.range))
        assertEquals(text.text.length + 2, padded.length)
        assertEquals(
            listOf(verse(1), verse(2), verse(3)),
            padded
                .getStringAnnotations(BibleReferenceAttribute.NAME, 0, padded.length)
                .map { BibleReference.fromAnnotation(it.item) },
        )
        indicator.range.forEach { offset ->
            assertEquals(
                listOf("1:GEN:1:2"),
                padded.getStringAnnotations(BibleReferenceAttribute.NAME, offset, offset + 1).map { it.item },
            )
        }
        assertEquals(
            1,
            padded
                .verseIndicators {
                    if (it.verseStart ==
                        2
                    ) {
                        BibleVerseIndicatorStyle(Color.Blue)
                    } else {
                        null
                    }
                }.size,
        )
    }

    @Test
    fun `a painted indicator fades with its verse and turns its number white on a dark highlight`() {
        val indicator =
            VerseIndicator(verse(2), 0..2, BibleVerseIndicatorStyle(Color.Blue, foregroundColor = Color.Red))

        val dimmed = indicator.painted(isInFocus = false, unfocusedAlpha = 0.4f, isOnDarkHighlight = true)
        val onDark = indicator.painted(isInFocus = true, unfocusedAlpha = 0.4f, isOnDarkHighlight = true)
        val plain = indicator.painted(isInFocus = true, unfocusedAlpha = 0.4f, isOnDarkHighlight = false)

        assertEquals(Color.Blue.copy(alpha = 0.4f), dimmed.style.backgroundColor)
        assertNull(dimmed.style.foregroundColor)
        assertEquals(Color.Blue, onDark.style.backgroundColor)
        assertEquals(Color.White, onDark.style.foregroundColor)
        assertEquals(Color.Red, plain.style.foregroundColor)
    }

    @Test
    fun `a dark highlight in a light theme turns its whole verse white`() {
        val text = labeledVerses()
        val verse2 = text.mergedRangeOf(verse(2))

        val recolored =
            text.withHighlightTextColors(
                listOf(verse2 to Color(0xFF2B4F8C)),
                Color.Black,
                isDarkTheme = false,
            )

        assertEquals(
            listOf(AnnotatedString.Range(SpanStyle(color = Color.White), verse2.first, verse2.last + 1)),
            recolored.spanStyles,
        )
    }

    @Test
    fun `a dark highlight in a light theme turns only its own footnote icons white`() {
        val text =
            buildAnnotatedString {
                append("a")
                append(ImageFootnoteMarker)
                append("b")
                append(ImageFootnoteMarker)
            }
        val inlineIds = { string: AnnotatedString -> string.getStringAnnotations(0, string.length).map { it.item } }

        val recolored = text.withHighlightTextColors(listOf(0..1 to Color(0xFF2B4F8C)), Color.Black, false)
        val darkTheme = text.withHighlightTextColors(listOf(0..1 to Color(0xFF2B4F8C)), Color.Black, true)

        val (whiteIcon, plainIcon) = inlineIds(recolored)
        assertTrue(whiteIcon != plainIcon)
        assertTrue(whiteIcon in BibleTextOptions().inlineContentMap)
        assertEquals(inlineIds(text), listOf(plainIcon, plainIcon))
        assertEquals(inlineIds(text), inlineIds(darkTheme))
    }

    @Test
    fun `a light highlight, or any highlight in a dark theme, gives only its verse number the full text color`() {
        val text = labeledVerses()
        val verse2 = text.mergedRangeOf(verse(2))
        val number = verse2.first until verse2.first + " 2\u00A0".length

        val light = text.withHighlightTextColors(listOf(verse2 to Color(0xFFFFF3A6)), Color.Black, isDarkTheme = false)
        val darkTheme =
            text.withHighlightTextColors(
                listOf(verse2 to Color(0xFF2B4F8C)),
                Color.Black,
                isDarkTheme = true,
            )

        val expected = listOf(AnnotatedString.Range(SpanStyle(color = Color.Black), number.first, number.last + 1))
        assertEquals(expected, light.spanStyles)
        assertEquals(expected, darkTheme.spanStyles)
    }

    /** The characters [reference] covers in this text, verse number included. */
    private fun AnnotatedString.mergedRangeOf(reference: BibleReference): IntRange =
        getStringAnnotations(BibleReferenceAttribute.NAME, 0, length)
            .single { BibleReference.fromAnnotation(it.item) == reference }
            .let { it.start until it.end }

    @Test
    fun `a highlight is dark when its luma over a white page is below half`() {
        assertTrue(Color(0xFF2B4F8C).isDarkHighlight())
        assertTrue(!Color(0xFFFFF3A6).isDarkHighlight())
        assertTrue(!Color(0xFF000000).copy(alpha = 0.2f).isDarkHighlight())
    }

    @Test
    fun `an indicator's foreground color recolors only its number`() {
        val text = labeledVerses()
        val indicators = text.verseIndicators { BibleVerseIndicatorStyle(Color.Blue, foregroundColor = Color.White) }

        val recolored = text.withIndicatorColors(indicators)

        assertEquals(
            indicators.map { AnnotatedString.Range(SpanStyle(color = Color.White), it.range.first, it.range.last + 1) },
            recolored.spanStyles,
        )
    }

    @Test
    fun `tapping an indicator reaches onVerseIndicatorTap and not onVerseTap`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        val verseTaps = mutableListOf<BibleReference>()
        setIndicatorContent(
            style = { if (it.verseStart == 2) BibleVerseIndicatorStyle(Color.Blue) else null },
            onVerseTap = { verseTaps += it },
            onVerseIndicatorTap = { indicatorTaps += it },
        )

        composeTestRule.onNodeWithContentDescription("2").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf(verse(2)), indicatorTaps)
        assertEquals(emptyList(), verseTaps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `an indicator's tap target grows to its minimum size and wins over the verse text it overlaps`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        val verseTaps = mutableListOf<BibleReference>()
        setIndicatorContent(
            style = { if (it.verseStart == 2) BibleVerseIndicatorStyle(Color.Blue) else null },
            onVerseTap = { verseTaps += it },
            onVerseIndicatorTap = { indicatorTaps += it },
        )
        val target = composeTestRule.onNodeWithContentDescription("2")
        val bounds = target.getBoundsInRoot()
        assertTrue(bounds.width >= 48.dp && bounds.height >= 48.dp)

        target.performTouchInput { click(Offset(width - 2f, height / 2f)) }
        composeTestRule.waitForIdle()

        assertEquals(listOf(verse(2)), indicatorTaps)
        assertEquals(emptyList(), verseTaps)
    }

    private val stackedIndicatorText = "\u00A01\u00A0\u00A0Light.\n \u00A02\u00A0\u00A0Amen."

    /** Verses 1 and 2 marked on consecutive lines at 12sp, where verse 2's tap target overlaps the "1" above it. */
    private fun setStackedIndicatorContent(onVerseIndicatorTap: (BibleReference) -> Unit) {
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns
            listOf(annotatedBlock("", marginTop = 0.dp).modified(text = labeledVerses(listOf("Light.\n", "Amen."))))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                androidx.compose.foundation.layout.Box(modifier = Modifier.width(400.dp)) {
                    BibleText(
                        reference = chapterReference,
                        textOptions = BibleTextOptions(fontSize = 12.sp),
                        verseIndicatorStyle = { BibleVerseIndicatorStyle(Color.Blue) },
                        onVerseIndicatorTap = onVerseIndicatorTap,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a tap where two indicators' targets overlap reaches the closer number`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        setStackedIndicatorContent(onVerseIndicatorTap = { indicatorTaps += it })
        val text = stackedIndicatorText
        val layout = textLayout(text)
        val firstNumber = layout.getBoundingBox(text.indexOf('1'))
        val secondTarget = composeTestRule.onNodeWithContentDescription("2").getBoundsInRoot()
        val textTop = composeTestRule.onNodeWithText(text).getBoundsInRoot().top
        assertTrue(secondTarget.top < textTop + with(composeTestRule.density) { firstNumber.center.y.toDp() })

        tapCharacter(text, text.indexOf('1'))
        tapCharacter(text, text.indexOf('2'))

        assertEquals(listOf(verse(1), verse(2)), indicatorTaps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `in a lazy list a tap where indicators in neighboring blocks overlap reaches the closer number`() {
        val verses = labeledVerses(listOf("Light.", "Amen."))
        val secondVerseStart = verses.indexOf(" 2")
        coEvery { mockVersionRepository.version(any()) } returns ltrVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns
            listOf(
                annotatedBlock("", marginTop = 0.dp).modified(text = verses.subSequence(0, secondVerseStart)),
                annotatedBlock(
                    "",
                    marginTop = 0.dp,
                ).modified(text = verses.subSequence(secondVerseStart, verses.length)),
            )
        val indicatorTaps = mutableListOf<BibleReference>()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val state = rememberBibleTextBlocksState(chapterReference, BibleTextOptions(fontSize = 12.sp))
                LazyColumn(modifier = Modifier.width(400.dp)) {
                    bibleTextBlocks(
                        state = state,
                        verseIndicatorStyle = { BibleVerseIndicatorStyle(Color.Blue) },
                        onVerseIndicatorTap = { indicatorTaps += it },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        val firstTarget = composeTestRule.onNodeWithContentDescription("1").getBoundsInRoot()
        val secondTarget = composeTestRule.onNodeWithContentDescription("2").getBoundsInRoot()
        val firstCenter = (firstTarget.top + firstTarget.bottom) / 2
        assertTrue(secondTarget.top < firstCenter)

        listOf(firstTarget, secondTarget).forEach { target ->
            val center =
                with(composeTestRule.density) {
                    Offset(((target.left + target.right) / 2).toPx(), ((target.top + target.bottom) / 2).toPx())
                }
            composeTestRule.onRoot().performTouchInput { click(center) }
            composeTestRule.waitForIdle()
        }

        assertEquals(listOf(verse(1), verse(2)), indicatorTaps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `an accessibility click opens an indicator's own verse after a touch on it was dragged away`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        setStackedIndicatorContent(onVerseIndicatorTap = { indicatorTaps += it })
        val text = stackedIndicatorText
        val firstNumber = textLayout(text).getBoundingBox(text.indexOf('1'))

        composeTestRule.onNodeWithText(text).performTouchInput {
            down(firstNumber.center)
            moveTo(Offset(width - 1f, height - 1f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("2").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()

        assertEquals(listOf(verse(2)), indicatorTaps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `in a right-to-left version an indicator's tap target sits on its marker`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        val style: (BibleReference) -> BibleVerseIndicatorStyle? = {
            if (it.verseStart == 2) BibleVerseIndicatorStyle(Color.Blue) else null
        }
        setIndicatorContent(style = style, onVerseIndicatorTap = { indicatorTaps += it }, version = rtlVersion)
        val labeled = labeledVerses()
        val text = labeled.withVerseIndicators(labeled.verseIndicators(style)).first.text
        val number = textLayout(text).getBoundingBox(text.indexOf("2\u00A0"))
        val textLeft = composeTestRule.onNodeWithText(text).getBoundsInRoot().left
        val markerCenter = textLeft + with(composeTestRule.density) { number.center.x.toDp() }
        val target = composeTestRule.onNodeWithContentDescription("2").getBoundsInRoot()

        tapCharacter(text, text.indexOf('2'))

        assertEquals(markerCenter.value, ((target.left + target.right) / 2).value, 2f)
        assertEquals(listOf(verse(2)), indicatorTaps)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a keyboard can focus an indicator and open its verse`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        setIndicatorContent(
            style = { if (it.verseStart == 2) BibleVerseIndicatorStyle(Color.Blue) else null },
            onVerseIndicatorTap = { indicatorTaps += it },
        )
        val target = composeTestRule.onNodeWithContentDescription("2")

        target.requestFocus()
        target.assertIsFocused()
        target.performKeyInput { pressKey(Key.Enter) }
        composeTestRule.waitForIdle()

        assertEquals(listOf(verse(2)), indicatorTaps)
    }

    /** Taps the leading quarter of the character at [index], which resolves to that character's own offset. */
    private fun tapCharacter(
        text: String,
        index: Int,
    ) {
        val box = textLayout(text).getBoundingBox(index)
        val position = Offset(box.left + box.width / 4, box.center.y)
        composeTestRule.onNodeWithText(text).performTouchInput { click(position) }
        composeTestRule.waitForIdle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `verse text away from an indicator still reaches onVerseTap`() {
        val indicatorTaps = mutableListOf<BibleReference>()
        val verseTaps = mutableListOf<BibleReference>()
        setIndicatorContent(
            text = labeledVerses(listOf("Light. ")),
            style = { BibleVerseIndicatorStyle(Color.Blue, minimumTouchTargetSize = DpSize(1.dp, 1.dp)) },
            onVerseTap = { verseTaps += it },
            onVerseIndicatorTap = { indicatorTaps += it },
        )

        tapCharacter("\u00A01\u00A0\u00A0Light. ", "\u00A01\u00A0\u00A0Light. ".indexOf('t'))

        assertEquals(listOf(verse(1)), verseTaps)
        assertEquals(emptyList(), indicatorTaps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a footnote marker still reaches onFootnoteTap when its verse has an indicator`() {
        val footnoteTaps = mutableListOf<BibleReference>()
        setIndicatorContent(
            text = labeledVerses(listOf("Light."), footnoteAfterVerse = 1),
            style = { BibleVerseIndicatorStyle(Color.Blue, minimumTouchTargetSize = DpSize(1.dp, 1.dp)) },
            onFootnoteTap = { footnoteTaps += it },
        )

        tapCharacter("\u00A01\u00A0\u00A0Light.※", "\u00A01\u00A0\u00A0Light.※".indexOf('※'))

        assertEquals(listOf(verse(1)), footnoteTaps)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `an indicator on a wrapped line puts its tap target on that line`() {
        setIndicatorContent(width = 120.dp)
        val labeled = labeledVerses()
        val text =
            labeled
                .withVerseIndicators(
                    labeled.verseIndicators { BibleVerseIndicatorStyle(Color.Blue) },
                ).first.text
        val layout = textLayout(text)
        val numberOffset = text.indexOf("3\u00A0")
        assertTrue(layout.getLineForOffset(numberOffset) > 0)

        val target = composeTestRule.onNodeWithContentDescription("3").getBoundsInRoot()
        val textTop = composeTestRule.onNodeWithText(text).getBoundsInRoot().top
        val lineCenter =
            with(composeTestRule.density) {
                val line = layout.getLineForOffset(numberOffset)
                ((layout.getLineTop(line) + layout.getLineBottom(line)) / 2).toDp()
            }

        assertEquals((textTop + lineCenter).value, ((target.top + target.bottom) / 2).value, 2f)
    }

    @Test
    fun `an indicator's content description overrides the verse number`() {
        setIndicatorContent(
            style = { BibleVerseIndicatorStyle(Color.Blue, contentDescription = "Notes on ${it.verseStart}") },
        )

        composeTestRule.onNodeWithContentDescription("Notes on 2").assertIsDisplayed()
    }

    @Test
    fun `no style leaves the plain rendering and its verse taps`() {
        val verseTaps = mutableListOf<BibleReference>()
        setIndicatorContent(
            text = labeledVerses(listOf("Light. ")),
            style = { null },
            onVerseTap = { verseTaps += it },
        )

        composeTestRule.onNodeWithContentDescription("1").assertDoesNotExist()
        composeTestRule.onNodeWithText("1\u00A0Light. ").performTouchInput { click(centerLeft + Offset(2f, 0f)) }
        composeTestRule.waitForIdle()

        assertEquals(listOf(verse(1)), verseTaps)
    }

    // endregion

    // region Hex Color Parsing

    @Test
    fun `toHighlightColorOrNull parses six digit hex as opaque`() {
        assertEquals(Color(0xFFFFFF00L), "#FFFF00".toHighlightColorOrNull())
    }

    @Test
    fun `toHighlightColorOrNull parses eight digit hex with alpha`() {
        assertEquals(Color(0x80FF0000L), "#80FF0000".toHighlightColorOrNull())
    }

    @Test
    fun `toHighlightColorOrNull parses a value without a leading hash`() {
        assertEquals(Color(0xFF00FF00L), "00FF00".toHighlightColorOrNull())
    }

    @Test
    fun `toHighlightColorOrNull returns null for invalid or wrong-length hex`() {
        assertNull("#ZZZZZZ".toHighlightColorOrNull())
        assertNull("#FFFF".toHighlightColorOrNull())
        assertNull("".toHighlightColorOrNull())
    }

    @Test
    fun `toHighlightColorOrNull reads three digits as doubled, as the Swift SDK does`() {
        assertEquals(Color(0xFFFF00AA), "#f0a".toHighlightColorOrNull())
    }

    // endregion
}
