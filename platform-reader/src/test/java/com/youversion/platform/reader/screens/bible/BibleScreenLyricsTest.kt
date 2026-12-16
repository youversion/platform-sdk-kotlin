package com.youversion.platform.reader.screens.bible

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BibleScreenLyricsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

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
                    single { mockk<BibleVersionRepository>(relaxed = true) }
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

    private fun lyricsTest(block: suspend ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit) =
        runTest {
            val fixture = ReaderLyricsFixture(this)
            fixture.catalog(audioBible("a"))
            fixture.chapter("a", genesis1)
            fixture.chapter("a", genesis2)
            val lyrics = fixture.viewModel(collectsEvents = false)
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = reader,
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                    lyricsViewModel = lyrics,
                )
                LaunchedEffect(composedActions) { composedActions.forEach(lyrics::onAction) }
            }
            fixture.sync()
            fixture.block(lyrics)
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
}
