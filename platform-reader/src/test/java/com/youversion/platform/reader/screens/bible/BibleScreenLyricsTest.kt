package com.youversion.platform.reader.screens.bible

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleIntroRepository
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.audio.Media
import com.youversion.platform.reader.audio.ReaderLyricsFixture
import com.youversion.platform.reader.audio.ReaderLyricsPhase
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.audio.ReaderPassage
import com.youversion.platform.reader.audio.ReaderPassageHost
import com.youversion.platform.reader.audio.audioBible
import com.youversion.platform.reader.audio.genesis1
import com.youversion.platform.reader.audio.genesis2
import com.youversion.platform.reader.audio.testVersion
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
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BibleScreenLyricsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val versionRepository = mockk<BibleVersionRepository>(relaxed = true)

    private val readerState =
        MutableStateFlow(BibleReaderViewModel.State(bibleReference = genesis1, bibleVersion = testVersion))

    private var holdsChapterSelection = false

    private val reader =
        mockk<BibleReaderViewModel>(relaxed = true) {
            every { state } returns readerState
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
}
