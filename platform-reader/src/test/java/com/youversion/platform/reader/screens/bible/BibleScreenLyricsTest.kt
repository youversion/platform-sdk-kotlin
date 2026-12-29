package com.youversion.platform.reader.screens.bible

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleIntroRepository
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.audio.Media
import com.youversion.platform.reader.audio.READER_AUDIO_DRAWER_TAG
import com.youversion.platform.reader.audio.READER_AUDIO_PLAYING_BARS_TAG
import com.youversion.platform.reader.audio.ReaderLyricsFixture
import com.youversion.platform.reader.audio.ReaderLyricsPhase
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.audio.ReaderPassage
import com.youversion.platform.reader.audio.ReaderPassageHost
import com.youversion.platform.reader.audio.audioBible
import com.youversion.platform.reader.audio.genesis1
import com.youversion.platform.reader.audio.genesis2
import com.youversion.platform.reader.audio.testVersion
import com.youversion.platform.reader.components.turnOnReducedMotion
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BibleScreenLyricsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val versionRepository = mockk<BibleVersionRepository>(relaxed = true)

    private val readerState =
        MutableStateFlow(BibleReaderViewModel.State(bibleReference = genesis1, bibleVersion = testVersion))

    private var holdsChapterSelection = false

    /** How often the reader's state was read, which each composition of the whole screen does. */
    private var readerStateReadCount = 0

    private val reader =
        mockk<BibleReaderViewModel>(relaxed = true) {
            every { state } answers {
                readerStateReadCount++
                readerState
            }
            every { onAction(any()) } answers {
                val action = firstArg<BibleReaderViewModel.Action>()
                if (action is BibleReaderViewModel.Action.SelectReference && !holdsChapterSelection) {
                    readerState.update { it.copy(bibleReference = action.reference) }
                }
            }
        }

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns listOf(mockk<BibleTextBlock>(relaxed = true))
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

    private var composedActions by mutableStateOf<List<ReaderLyricsViewModel.Action>>(emptyList())

    private fun lyricsTest(
        onReferencesClick: () -> Unit = {},
        bottomBar: @Composable (() -> Unit)? = null,
        readerWidth: Dp = Dp.Unspecified,
        audioMode: BibleReaderAudioMode = BibleReaderAudioMode.Lyrics,
        prepare: () -> Unit = {},
        block: suspend ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit,
    ) = runTest {
        val fixture = ReaderLyricsFixture(this)
        fixture.catalog(audioBible("a"))
        fixture.chapter("a", genesis1)
        fixture.chapter("a", genesis2)
        val lyrics =
            fixture.viewModel(
                passageHost =
                    ReaderPassageHost(
                        passages = readerState.map { ReaderPassage(it.audioReference, it.bibleVersion) },
                        openChapter = { reference ->
                            reader.onAction(BibleReaderViewModel.Action.SelectReference(reference))
                        },
                    ),
                audioMode = audioMode,
            )
        prepare()
        composeTestRule.setContent {
            Box(modifier = Modifier.width(readerWidth)) {
                BibleScreen(
                    viewModel = reader,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    bottomBar = bottomBar,
                    onReferencesClick = onReferencesClick,
                    onVersionsClick = {},
                    onFontsClick = {},
                    lyricsViewModel = lyrics,
                )
            }
            LaunchedEffect(composedActions) { composedActions.forEach(lyrics::onAction) }
        }
        fixture.sync()
        fixture.block(lyrics)
    }

    private fun stubFailedTextLoad() {
        coEvery { versionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns null
    }

    /** Stubs a chapter of [verseCount] one-line blocks reading `Verse 1`, `Verse 2`, and so on. */
    private fun stubLongChapter(verseCount: Int = 60) {
        coEvery { versionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns
            (1..verseCount).map {
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    rows = emptyList(),
                    text = AnnotatedString("Verse text $it"),
                    chapter = 1,
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 8.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = emptyList(),
                )
            }
    }

    private fun drawerTest(
        bottomBar: @Composable (() -> Unit)? = null,
        prepare: () -> Unit = {},
        block: suspend ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit,
    ) = lyricsTest(
        bottomBar = bottomBar,
        audioMode = BibleReaderAudioMode.Drawer,
        prepare = {
            stubLongChapter()
            prepare()
        },
    ) { lyrics ->
        composeTestRule.onNodeWithContentDescription("Play").performClick()
        sync()
        assertTrue(lyrics.state.value.isDrawerExpanded)
        block(lyrics)
    }

    private val drawer: SemanticsNodeInteraction
        get() = composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG)

    /** The control labeled [label] in the drawer, which shares some labels with the reader's toolbars. */
    private fun drawerControl(label: String): SemanticsNodeInteraction =
        composeTestRule.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag(READER_AUDIO_DRAWER_TAG)))

    /** The toolbar's Play button while the drawer has a session, when only it reports progress as its state. */
    private val progressButton: SemanticsNodeInteraction
        get() =
            composeTestRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription) and hasClickAction() and
                    !hasAnyAncestor(hasTestTag(READER_AUDIO_DRAWER_TAG)),
            )

    private fun swipeText(block: TouchInjectionScope.() -> Unit) {
        composeTestRule.onNode(hasScrollToIndexAction()).performTouchInput(block)
        composeTestRule.waitForIdle()
    }

    private fun ReaderLyricsFixture.sync() {
        repeat(3) {
            composeTestRule.waitForIdle()
            settle()
        }
    }

    @Test
    fun `the reader's Play button opens Lyrics on the chapter it shows`() =
        lyricsTest { lyrics ->
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            composeTestRule.onNodeWithText("In the beginning").assertIsDisplayed()
            assertEquals(genesis1, assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase).reference)
            assertEquals(listOf(genesis1), transport.plays.map { it.reference })
        }

    private fun top(label: String) = composeTestRule.onNodeWithContentDescription(label).getUnclippedBoundsInRoot().top

    @Test
    @Config(qualifiers = "w800dp-h1000dp")
    fun `a wide reader puts Play beside Search in the top toolbar, where it opens Lyrics`() =
        lyricsTest { lyrics ->
            assertEquals(top("Search"), top("Play"))

            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase)
        }

    @Test
    @Config(qualifiers = "w800dp-h1000dp")
    fun `a narrow reader on a wide device keeps Play in the bottom toolbar and Search on top`() =
        lyricsTest(readerWidth = 400.dp) {
            assertEquals(top("Next chapter"), top("Play"))
            assertTrue(top("Search") < top("Play"))
        }

    @Test
    fun `Play waits in place, disabled, for a slow lookup, and leaves when the chapter has no audio`() =
        lyricsTest { lyrics ->
            val held = holdChapter("a", genesis2)
            val place = composeTestRule.onNodeWithContentDescription("Play").getUnclippedBoundsInRoot()

            readerState.update { it.copy(bibleReference = genesis2) }
            sync()

            val play = composeTestRule.onNodeWithContentDescription("Play")
            play.assertIsNotEnabled()
            assertEquals(place, play.getUnclippedBoundsInRoot())
            play.performClick()
            sync()
            assertIs<ReaderLyricsPhase.Idle>(lyrics.state.value.phase)
            assertEquals(emptyList(), transport.plays.toList())

            held.complete(null)
            sync()
            play.assertDoesNotExist()
        }

    @Test
    fun `a chapter step in Lyrics shows that chapter in the reader without its intro, and plays it`() =
        lyricsTest { lyrics ->
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            composeTestRule.onNodeWithContentDescription("Next chapter").performClick()
            sync()

            verify { reader.onAction(BibleReaderViewModel.Action.SelectReference(genesis2)) }
            verify(exactly = 0) { reader.onAction(BibleReaderViewModel.Action.GoToNextChapter) }
            assertEquals(genesis2, assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase).reference)
            assertEquals(listOf(genesis1, genesis2), transport.plays.map { it.reference })
        }

    @Test
    fun `a chapter step waits out a held version fetch before it is acknowledged`() =
        lyricsTest { lyrics ->
            readerState.value = BibleReaderViewModel.State(bibleReference = genesis2, bibleVersion = testVersion)
            sync()
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            holdsChapterSelection = true
            composeTestRule.onNodeWithContentDescription("Previous chapter").performClick()
            sync()

            val waiting = assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase)
            assertEquals(genesis1, waiting.reference)

            holdsChapterSelection = false
            readerState.value = BibleReaderViewModel.State(bibleReference = genesis1, bibleVersion = testVersion)
            sync()

            val active = assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase)
            assertEquals(genesis1, active.reference)
            assertIs<Media.Ready>(active.media)
            assertEquals(listOf(genesis2, genesis1), transport.plays.map { it.reference })
        }

    @Test
    fun `steps to the next chapter and back before the reader reports still play the chapter they end on`() =
        lyricsTest { lyrics ->
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            composedActions =
                listOf(
                    ReaderLyricsViewModel.Action.GoToAdjacentChapter(isNext = true),
                    ReaderLyricsViewModel.Action.GoToAdjacentChapter(isNext = false),
                )
            sync()

            val active = assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase)
            assertEquals(genesis1, active.reference)
            assertIs<Media.Ready>(active.media)
            assertEquals(listOf(genesis1, genesis1), transport.plays.map { it.reference })
        }

    @Test
    fun `a book intro in the reader offers no Play button`() =
        lyricsTest { lyrics ->
            readerState.update { it.copy(introBookUSFM = "EXO", introPassageId = "EXO.INTRO1") }
            sync()

            composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
            assertIs<ReaderLyricsPhase.Idle>(lyrics.state.value.phase)
        }

    @Test
    fun `with Lyrics open the offline banner stays out of the accessibility tree`() =
        lyricsTest(
            prepare = {
                stubFailedTextLoad()
                readerState.value =
                    BibleReaderViewModel.State(bibleReference = genesis1, bibleVersion = testVersion)
            },
        ) { lyrics ->
            sync()

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule
                    .onAllNodesWithText(
                        "difficulties with your connection",
                        substring = true,
                    ).fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            composeTestRule
                .onNodeWithText(
                    "difficulties with your connection",
                    substring = true,
                ).assertDoesNotExist()
            assertIs<ReaderLyricsPhase.Active>(lyrics.state.value.phase)
        }

    @Test
    fun `stopping the screen stops lyrics audio and leaves Lyrics`() =
        lyricsTest { lyrics ->
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()
            assertTrue(transport.isAudible)

            composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            sync()

            assertNull(transport.state.value.activeOwnerId)
            assertIs<ReaderLyricsPhase.Idle>(lyrics.state.value.phase)
        }

    @Test
    fun `rotating the screen leaves lyrics audio playing and Lyrics active`() =
        lyricsTest { lyrics ->
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            composeTestRule.activityRule.scenario.recreate()
            sync()

            assertTrue(transport.isAudible)
            assertTrue(lyrics.state.value.isLyricsOpen)
        }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `with Lyrics open Tab and Enter cannot activate the reader passage`() {
        var referencesClicks = 0
        lyricsTest(onReferencesClick = { referencesClicks++ }) { lyrics ->
            val passage = composeTestRule.onNode(hasText("GEN 1") and hasClickAction())
            passage.requestFocus()
            passage.assertIsFocused()
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()

            composeTestRule.onNodeWithText("GEN 1").assertDoesNotExist()
            val clicksWhileLyricsOpen = referencesClicks
            composeTestRule.onRoot().performKeyInput { pressKey(Key.Enter) }
            composeTestRule.onRoot().performKeyInput {
                repeat(12) { pressKey(Key.Tab) }
                pressKey(Key.Enter)
            }
            sync()
            assertEquals(clicksWhileLyricsOpen, referencesClicks)

            lyrics.onAction(ReaderLyricsViewModel.Action.Back)
            sync()

            val passageAfterClose = composeTestRule.onNode(hasText("GEN 1") and hasClickAction())
            passageAfterClose.requestFocus()
            passageAfterClose.assertIsFocused()
            passageAfterClose.performKeyInput { pressKey(Key.Enter) }
            sync()
            assertEquals(clicksWhileLyricsOpen + 1, referencesClicks)
        }
    }

    @Test
    fun `position ticks while Lyrics is open do not recompose the reader behind it`() {
        var readerCompositions = 0
        lyricsTest(bottomBar = { SideEffect { readerCompositions++ } }) {
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            sync()
            val compositionsAfterOpen = readerCompositions

            listOf(600L, 1_200L, 1_800L, 2_400L).forEach {
                transport.tick(it)
                composeTestRule.waitForIdle()
            }

            assertEquals(compositionsAfterOpen, readerCompositions)
        }
    }

    @Test
    fun `in Drawer mode Play opens the drawer and the chapter stays in sight and reachable`() =
        drawerTest {
            drawer.assertIsDisplayed()
            composeTestRule.onNodeWithText("Verse text 1").assertIsDisplayed()
            composeTestRule.onNodeWithText("GEN 1").assertIsDisplayed()
            assertTrue(transport.isAudible)
            assertEquals(listOf(genesis1), transport.plays.map { it.reference })
        }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `on a short screen with a host bottom bar the drawer leaves room for the text and the bottom toolbar`() =
        drawerTest(bottomBar = { Text("Host bar") }) { lyrics ->
            composeTestRule.onNodeWithText("Host bar").assertIsDisplayed()
            val text = composeTestRule.onNode(hasScrollToIndexAction())
            val drawerBounds = drawer.assertIsDisplayed().getBoundsInRoot()
            val textBounds = text.assertIsDisplayed().getBoundsInRoot()
            val toolbar = composeTestRule.onNode(hasText("GEN 1") and hasClickAction()).assertIsDisplayed()
            val toolbarBounds = toolbar.getBoundsInRoot()
            assertTrue(textBounds.height >= 64.dp, "the text is ${textBounds.height} high")
            assertTrue(drawerBounds.height >= 64.dp, "the drawer is ${drawerBounds.height} high")
            assertTrue(textBounds.bottom <= drawerBounds.top)
            assertTrue(drawerBounds.bottom <= toolbarBounds.top)

            drawerControl("Collapse audio controls").performScrollTo().performClick()
            sync()

            drawer.assertDoesNotExist()
            assertTrue(lyrics.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
            assertEquals(toolbar.getBoundsInRoot().height, toolbarBounds.height)
        }

    @Test
    fun `maxAudioDrawerHeight leaves the toolbar whole and the text its minimum, or half when height is short`() {
        assertEquals(522.dp, maxAudioDrawerHeight(650.dp))
        assertEquals(88.dp, maxAudioDrawerHeight(216.dp))
        assertEquals(72.dp, maxAudioDrawerHeight(200.dp))
        assertEquals(50.dp, maxAudioDrawerHeight(156.dp))
        assertEquals(0.dp, maxAudioDrawerHeight(56.dp))
        assertEquals(0.dp, maxAudioDrawerHeight(40.dp))
        assertEquals(0.dp, maxAudioDrawerHeight(0.dp))
    }

    @Test
    fun `scrolling the text keeps the drawer open, the toolbars in place, and playback as it was`() =
        drawerTest { lyrics ->
            transport.tick(1_500)
            val search = composeTestRule.onNodeWithContentDescription("Search")
            val searchPlace = search.getUnclippedBoundsInRoot()

            swipeText { swipeUp() }
            composeTestRule.onNodeWithText("Verse text 1").assertDoesNotExist()
            swipeText { swipeDown() }
            composeTestRule.onNodeWithText("Verse text 1").assertExists()
            swipeText { swipeUp() }

            drawer.assertIsDisplayed()
            assertTrue(lyrics.state.value.isDrawerExpanded)
            assertEquals(searchPlace, search.getUnclippedBoundsInRoot())
            progressButton.assertIsDisplayed().assertIsEnabled()
            composeTestRule.onNodeWithTag(READER_AUDIO_PLAYING_BARS_TAG, useUnmergedTree = true).assertIsDisplayed()
            assertTrue(transport.isAudible)
            assertEquals(1_500, transport.state.value.positionMilliseconds)
            assertEquals(emptyList(), transport.seeks)
        }

    @Test
    fun `a toolbar scrolled away comes back when a drawer session starts`() =
        lyricsTest(audioMode = BibleReaderAudioMode.Drawer, prepare = { stubLongChapter() }) { lyrics ->
            val search = composeTestRule.onNodeWithContentDescription("Search")
            val searchPlace = search.getUnclippedBoundsInRoot()
            swipeText { swipeUp() }
            assertTrue(search.getUnclippedBoundsInRoot().top < searchPlace.top)

            lyrics.onAction(ReaderLyricsViewModel.Action.Open)
            sync()

            assertEquals(searchPlace, search.getUnclippedBoundsInRoot())
            progressButton.assertIsDisplayed().assertIsEnabled()
        }

    @Test
    fun `dragging the top toolbar itself does not hide it while the drawer has a session`() =
        drawerTest {
            val search = composeTestRule.onNodeWithContentDescription("Search")
            val searchPlace = search.getUnclippedBoundsInRoot()

            search.performTouchInput { swipeUp(startY = centerY, endY = centerY - 200f) }
            composeTestRule.waitForIdle()

            assertEquals(searchPlace, search.getUnclippedBoundsInRoot())
        }

    @Test
    fun `the toolbars hide on scroll again after the drawer session ends`() =
        drawerTest { lyrics ->
            val search = composeTestRule.onNodeWithContentDescription("Search")
            val searchPlace = search.getUnclippedBoundsInRoot()
            lyrics.onAction(ReaderLyricsViewModel.Action.Release)
            sync()

            swipeText { swipeUp() }

            assertTrue(search.getUnclippedBoundsInRoot().top < searchPlace.top)
        }

    @Test
    fun `the toolbar button shows progress and playing bars while the drawer is open and while it is closed`() =
        drawerTest { lyrics ->
            val bars = composeTestRule.onNodeWithTag(READER_AUDIO_PLAYING_BARS_TAG, useUnmergedTree = true)
            transport.tick(1_500)
            composeTestRule.waitForIdle()
            progressButton.assert(hasStateDescription("25%")).assert(hasContentDescription("Collapse audio controls"))
            bars.assertIsDisplayed()

            progressButton.performClick()
            sync()

            drawer.assertDoesNotExist()
            assertTrue(lyrics.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
            transport.tick(3_000)
            composeTestRule.waitForIdle()
            progressButton.assert(hasStateDescription("50%")).assert(hasContentDescription("Expand audio controls"))
            bars.assertIsDisplayed()

            progressButton.performClick()
            sync()

            drawer.assertIsDisplayed()
            assertEquals(3_000, transport.state.value.positionMilliseconds)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `reopening a paused drawer leaves it paused, with no playing bars`() =
        drawerTest {
            transport.tick(1_500)
            drawerControl("Pause").performClick()
            drawerControl("Collapse audio controls").performClick()
            sync()
            drawer.assertDoesNotExist()

            progressButton.performClick()
            sync()

            drawerControl("Play").assertIsDisplayed()
            composeTestRule
                .onNodeWithTag(
                    READER_AUDIO_PLAYING_BARS_TAG,
                    useUnmergedTree = true,
                ).assertDoesNotExist()
            assertEquals(1_500, transport.state.value.positionMilliseconds)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `system Back collapses an open drawer and keeps playing, and a closed one lets Back through`() =
        drawerTest { lyrics ->
            val dispatcher = composeTestRule.activity.onBackPressedDispatcher

            composeTestRule.runOnUiThread { dispatcher.onBackPressed() }
            sync()

            drawer.assertDoesNotExist()
            assertTrue(lyrics.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
            assertFalse(dispatcher.hasEnabledCallbacks())
        }

    @Test
    fun `stopping the screen stops a collapsed drawer's audio and ends its session`() =
        drawerTest { lyrics ->
            lyrics.onAction(ReaderLyricsViewModel.Action.ToggleControls)
            sync()

            composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            sync()

            assertNull(transport.state.value.activeOwnerId)
            assertIs<ReaderLyricsPhase.Idle>(lyrics.state.value.phase)
        }

    @Test
    fun `rotating the screen leaves the drawer's audio playing`() =
        drawerTest { lyrics ->
            composeTestRule.activityRule.scenario.recreate()
            sync()

            assertTrue(transport.isAudible)
            assertTrue(lyrics.state.value.isDrawerExpanded)
        }

    @Test
    fun `the verse action sheet hides the drawer without stopping its audio, and it returns after`() =
        drawerTest { lyrics ->
            readerState.update { it.copy(selectedVerses = setOf(genesis1), showsVerseActionSheet = true) }
            sync()

            drawer.assertDoesNotExist()
            assertTrue(transport.isAudible)
            assertTrue(lyrics.state.value.isDrawerExpanded)

            readerState.update { it.copy(selectedVerses = emptySet(), showsVerseActionSheet = false) }
            sync()

            drawer.assertIsDisplayed()
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `a chapter step in the drawer moves the reader's text with the audio`() =
        drawerTest { lyrics ->
            drawerControl("Next chapter").performClick()
            sync()

            composeTestRule.onNodeWithText("GEN 2").assertIsDisplayed()
            assertTrue(lyrics.state.value.isDrawerExpanded)
            assertEquals(listOf(genesis1, genesis2), transport.plays.map { it.reference })
        }

    @Test
    fun `with reduced motion the drawer fades instead of sliding`() =
        lyricsTest(
            audioMode = BibleReaderAudioMode.Drawer,
            prepare = {
                turnOnReducedMotion()
                stubLongChapter()
            },
        ) {
            composeTestRule.mainClock.autoAdvance = false
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
            val firstHeight = drawer.getBoundsInRoot().height

            composeTestRule.mainClock.autoAdvance = true
            composeTestRule.waitForIdle()

            assertEquals(drawer.getBoundsInRoot().height, firstHeight)
        }

    @Test
    fun `without reduced motion the drawer slides up`() =
        lyricsTest(audioMode = BibleReaderAudioMode.Drawer, prepare = { stubLongChapter() }) {
            composeTestRule.mainClock.autoAdvance = false
            composeTestRule.onNodeWithContentDescription("Play").performClick()
            repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
            val firstHeight = drawer.getBoundsInRoot().height

            composeTestRule.mainClock.autoAdvance = true
            composeTestRule.waitForIdle()

            assertTrue(firstHeight < drawer.getBoundsInRoot().height, "started at $firstHeight")
        }

    @Test
    fun `position ticks in Drawer mode do not recompose the reader around the drawer`() {
        var barCompositions = 0
        drawerTest(bottomBar = { SideEffect { barCompositions++ } }) {
            listOf(600L, 1_200L).forEach {
                transport.tick(it)
                composeTestRule.waitForIdle()
            }
            val readsBefore = readerStateReadCount
            val barCompositionsBefore = barCompositions

            listOf(1_800L, 2_400L, 3_000L).forEach {
                transport.tick(it)
                composeTestRule.waitForIdle()
            }

            assertEquals(readsBefore, readerStateReadCount)
            assertEquals(barCompositionsBefore, barCompositions)
            progressButton.assert(hasStateDescription("50%"))
        }
    }
}
