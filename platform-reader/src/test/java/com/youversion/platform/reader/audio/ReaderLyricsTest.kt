package com.youversion.platform.reader.audio

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderLyricsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var textCompositions = 0

    private fun lyricsTest(block: suspend ReaderLyricsFixture.() -> Unit) =
        runTest {
            val fixture = ReaderLyricsFixture(this)
            fixture.catalog(audioBible("a"))
            fixture.chapter("a", genesis1)
            fixture.chapter("a", genesis2)
            fixture.block()
        }

    private fun ReaderLyricsFixture.showLyrics(viewModel: ReaderLyricsViewModel) {
        viewModel.openOn(genesis1)
        composeTestRule.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalLyricsTextCompositionObserver provides { textCompositions++ }) {
                ReaderLyrics(state = state, onAction = viewModel::onAction)
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun click(label: String) {
        composeTestRule.onNodeWithContentDescription(label).performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `each control has its own label and a target at least 48 dp square`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter("b", genesis1)
            val viewModel = viewModel()
            showLyrics(viewModel)
            transport.tick(3_500)
            composeTestRule.waitForIdle()

            val labels =
                listOf(
                    "Back",
                    "Bible Version Details",
                    "Previous chapter",
                    "Verse 1",
                    "Pause",
                    "Next chapter",
                    "Switch Narrator",
                    "Sleep Timer",
                    "Collapse audio controls",
                )
            val minimum = with(composeTestRule.density) { 48.dp.toPx() }
            labels.forEach { label ->
                val bounds = composeTestRule.onNodeWithContentDescription(label).fetchSemanticsNode().touchBoundsInRoot
                assertTrue(bounds.width >= minimum && bounds.height >= minimum, "$label is $bounds")
            }
            composeTestRule.onNodeWithContentDescription("Previous chapter").assertIsNotEnabled()
        }

    @Test
    fun `a verse step names the verse it goes to, unlike the chapter step`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Verse 2")

            assertEquals(3_000, transport.state.value.positionMilliseconds)
            composeTestRule.onNodeWithText("Empty").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Verse 1").assertIsDisplayed()
            assertEquals(genesis1, viewModel.active.reference)
        }

    @Test
    fun `compact controls show Play when paused, and expanding keeps the session`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)
            click("Pause")

            click("Collapse audio controls")

            composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Next chapter").assertDoesNotExist()
            composeTestRule.onNodeWithText("In the beginning").assertIsDisplayed()

            click("Expand audio controls")

            composeTestRule.onNodeWithContentDescription("Next chapter").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `a tap on empty lyrics space does not reach the screen behind it`() =
        lyricsTest {
            val viewModel = viewModel()
            var passedThrough = 0
            viewModel.openOn(genesis1)
            composeTestRule.setContent {
                val state by viewModel.state.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().clickable { passedThrough++ })
                    ReaderLyrics(state = state, onAction = viewModel::onAction)
                }
            }
            composeTestRule.waitForIdle()

            composeTestRule.onRoot().performTouchInput {
                down(Offset(center.x, 24.dp.toPx()))
                up()
            }
            composeTestRule.waitForIdle()

            assertEquals(0, passedThrough)
            composeTestRule.onNodeWithContentDescription("Collapse audio controls").assertIsDisplayed()
        }

    @Test
    fun `pause stays enabled while the next chapter loads`() =
        lyricsTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Next chapter")
            composeTestRule.onNodeWithContentDescription("Pause").assertIsEnabled()
            click("Pause")
            held.complete(audioChapter("a", genesis2))
            settle()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
            assertFalse(transport.isAudible)
        }

    @Test
    fun `a narrator below the fold can be scrolled to`() =
        lyricsTest {
            val narrators = (1..12).map { audioBible("n$it") }
            catalog(*narrators.toTypedArray())
            narrators.forEach { chapter(it.id, genesis1) }
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Switch Narrator")
            composeTestRule.onNodeWithText("Narrator n12").performScrollTo().assertIsDisplayed()
        }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a right-to-left version lays out Latin lyrics right to left`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.showInReader(
                genesis1,
                BibleVersion(
                    id = VERSION_ID,
                    abbreviation = "NIV",
                    books = testVersion.books,
                    textDirection = "rtl",
                ),
            )
            viewModel.onAction(Action.Open)
            composeTestRule.setContent {
                val state by viewModel.state.collectAsStateWithLifecycle()
                ReaderLyrics(state = state, onAction = viewModel::onAction)
            }
            composeTestRule.waitForIdle()

            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            composeTestRule
                .onNodeWithText(
                    "In the beginning",
                ).fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)
            assertEquals(ResolvedTextDirection.Rtl, layouts.first().getParagraphDirection(0))
            val previous =
                composeTestRule
                    .onNodeWithContentDescription("Previous chapter")
                    .fetchSemanticsNode()
                    .boundsInRoot.left
            val next =
                composeTestRule
                    .onNodeWithContentDescription("Next chapter")
                    .fetchSemanticsNode()
                    .boundsInRoot.left
            assertTrue(previous < next)
        }

    @Test
    fun `system Back closes Lyrics and stops its audio`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)

            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithContentDescription("Collapse audio controls").assertDoesNotExist()
            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            assertFalse(transport.isAudible)
        }

    @Test
    fun `Back from the narrator sheet dismisses only the sheet`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter("b", genesis1)
            val viewModel = viewModel()
            showLyrics(viewModel)
            click("Switch Narrator")
            composeTestRule.onNodeWithText("Narrator b").assertIsDisplayed()

            composeTestRule.runOnUiThread {
                assertNotNull(
                    ShadowDialog.getLatestDialog() as? ComponentDialog,
                ).onBackPressedDispatcher.onBackPressed()
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("Narrator b").assertDoesNotExist()
            assertIs<ReaderLyricsPhase.Active>(viewModel.state.value.phase)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `the attribution control shows the narrator's full title and copyright`() =
        lyricsTest {
            catalog(audioBible("a", isDramatized = true, copyright = "Recording © 2011 Narrator a"))
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Bible Version Details")

            composeTestRule.onNodeWithText("Narrator a (Dramatized)").assertIsDisplayed()
            composeTestRule.onNodeWithText("Recording © 2011 Narrator a").assertIsDisplayed()
        }

    @Test
    fun `the sleep timer offers Off and each length, and arms the one chosen`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Sleep Timer")

            listOf("Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "1 hour", "2 hours").forEach {
                composeTestRule.onNodeWithText(it).assertIsDisplayed()
            }
            composeTestRule.onNodeWithText("Off").assertIsSelected()
            composeTestRule.onNodeWithText("15 minutes").assertIsNotSelected()
            composeTestRule.onNodeWithText("15 minutes").performClick()
            composeTestRule.waitForIdle()

            assertEquals(15.minutes, assertIs<Sleep.Armed>(viewModel.active.sleep).duration)
            composeTestRule.onNodeWithText("5 minutes").assertDoesNotExist()

            click("Sleep Timer")
            composeTestRule.onNodeWithText("15 minutes").assertIsSelected()
            composeTestRule.onNodeWithText("Off").assertIsNotSelected()
        }

    @Config(sdk = [23])
    @Test
    fun `on API 23 the sleep timer lengths are numbers of minutes`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Sleep Timer")

            listOf("5", "10", "15", "30", "60", "120").forEach {
                composeTestRule.onNodeWithText(it).assertIsDisplayed()
            }
        }

    @Test
    fun `position ticks inside one verse do not recompose the text`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)
            val compositions = textCompositions

            listOf(600L, 1_200L, 1_800L, 2_400L).forEach {
                transport.tick(it)
                composeTestRule.waitForIdle()
            }

            assertEquals(compositions, textCompositions)
            val progress =
                composeTestRule
                    .onNodeWithContentDescription("Playback progress")
                    .fetchSemanticsNode()
                    .config[SemanticsProperties.ProgressBarRangeInfo]
            assertEquals(0.4f, progress.current, 0.01f)
        }

    @Test
    fun `with reduced motion the next verse replaces the last without a transition`() =
        lyricsTest {
            Settings.Global.putFloat(
                composeTestRule.activity.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                0f,
            )
            val viewModel = viewModel()
            showLyrics(viewModel)
            composeTestRule.mainClock.autoAdvance = false

            transport.tick(3_500)
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.mainClock.advanceTimeByFrame()

            composeTestRule.onAllNodesWithText("In the beginning").assertCountEquals(0)
            composeTestRule.onNodeWithText("Empty").assertIsDisplayed()
        }

    @Test
    fun `without reduced motion the verses cross-fade`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)
            composeTestRule.mainClock.autoAdvance = false

            transport.tick(3_500)
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.mainClock.advanceTimeByFrame()

            composeTestRule.onAllNodesWithText("In the beginning").assertCountEquals(1)
            composeTestRule.onAllNodesWithText("Empty").assertCountEquals(1)
        }

    @Test
    fun `the scrubber seeks once, when it is let go`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)
            val scrubber = composeTestRule.onNodeWithContentDescription("Playback progress")

            scrubber.performTouchInput {
                down(Offset(width * 0.1f, centerY))
                repeat(10) { moveBy(Offset(width * 0.04f, 0f)) }
            }
            composeTestRule.waitForIdle()

            assertEquals(emptyList(), transport.seeks)

            scrubber.performTouchInput { up() }
            composeTestRule.waitForIdle()

            assertEquals(1, transport.seeks.size)
            assertTrue(transport.seeks.single() in 2_000L..4_000L, "seeked to ${transport.seeks.single()}")
            assertEquals(transport.seeks.single(), transport.state.value.positionMilliseconds)
        }

    @Test
    fun `scrolling the chapter text does not seek`() =
        lyricsTest {
            catalog(audioBible("a", hasTimings = false))
            chapter("a", genesis1, timings = null)
            val longChapter = (1..60).associateWith { "Verse $it of a chapter long enough to scroll." }
            val viewModel = viewModel(verseTexts = { longChapter })
            showLyrics(viewModel)

            composeTestRule.onNodeWithText("Verse 1 of", substring = true).performTouchInput { swipeUp() }
            composeTestRule.waitForIdle()

            assertEquals(emptyList(), transport.seeks)
            assertEquals(0, transport.state.value.positionMilliseconds)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `stopping the screen stops lyrics audio and leaves Lyrics`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)
            assertTrue(transport.isAudible)

            composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            composeTestRule.waitForIdle()

            assertFalse(transport.isAudible)
            assertEquals(null, transport.state.value.activeOwnerId)
            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
        }

    @Test
    fun `rotating the screen leaves lyrics audio playing and Lyrics active`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)
            assertTrue(transport.isAudible)

            composeTestRule.activityRule.scenario.recreate()
            composeTestRule.setContent {
                val state by viewModel.state.collectAsStateWithLifecycle()
                ReaderLyrics(state = state, onAction = viewModel::onAction)
            }
            composeTestRule.waitForIdle()

            assertTrue(transport.isAudible)
            assertIs<ReaderLyricsPhase.Active>(viewModel.state.value.phase)
            composeTestRule.onNodeWithText("In the beginning").assertIsDisplayed()
        }

    @Test
    fun `Back in Lyrics shows the reader again and leaves the session closed`() =
        lyricsTest {
            val viewModel = viewModel()
            showLyrics(viewModel)

            click("Back")

            composeTestRule.onNodeWithText("In the beginning").assertDoesNotExist()
            assertEquals(ReaderLyricsPhase.Idle::class, viewModel.state.value.phase::class)
            assertFalse(transport.isAudible)
            viewModel.onAction(Action.Open)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("In the beginning").assertIsDisplayed()
        }

    @Test
    fun `a non-contiguous verse cue announces its separate verses instead of a range`() =
        lyricsTest {
            chapter(
                "a",
                genesis1,
                timings =
                    listOf(
                        AudioBibleTiming("GEN.1.1", 200, 2_000),
                        AudioBibleTiming("GEN.1.2+GEN.1.4", 2_000, 5_000),
                    ),
            )
            val viewModel = viewModel()
            showLyrics(viewModel)

            composeTestRule.onNodeWithContentDescription("Verses 2, 4").assertIsDisplayed()
        }
}
