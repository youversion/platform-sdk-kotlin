package com.youversion.platform.reader.audio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.reader.screens.bible.ReaderAudioDrawerHost
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderAudioDrawerTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun drawerTest(block: suspend ReaderLyricsFixture.() -> Unit) =
        runTest {
            val fixture = ReaderLyricsFixture(this)
            fixture.catalog(
                audioBible("a", isDramatized = true, copyright = "Recording © 2011 Narrator a"),
                audioBible("b"),
            )
            listOf("a", "b").forEach { id ->
                fixture.chapter(id, genesis1)
                fixture.chapter(id, genesis2)
            }
            fixture.block()
        }

    private fun ReaderLyricsFixture.showDrawer(maxHeight: Dp = Dp.Unspecified): ReaderLyricsViewModel {
        val viewModel = viewModel(audioMode = BibleReaderAudioMode.Drawer)
        viewModel.openOn(genesis1)
        composeTestRule.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            ReaderAudioDrawer(
                state = state,
                onAction = viewModel::onAction,
                modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
            )
        }
        composeTestRule.waitForIdle()
        assertTrue(viewModel.state.value.isDrawerExpanded)
        return viewModel
    }

    private fun click(label: String) {
        composeTestRule.onNodeWithContentDescription(label).performClick()
        composeTestRule.waitForIdle()
    }

    private fun swipeDrawer(block: TouchInjectionScope.() -> Unit) {
        composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG).performTouchInput(block)
        composeTestRule.waitForIdle()
    }

    /** Drags from [start], within the drawer, by [xDp] and [yDp]. */
    private fun TouchInjectionScope.dragBy(
        start: Offset,
        xDp: Int,
        yDp: Int,
    ) = swipe(start = start, end = start + Offset(xDp.dp.toPx(), yDp.dp.toPx()))

    private val TouchInjectionScope.handle: Offset
        get() = Offset(width / 2f, 12.dp.toPx())

    @Test
    fun `each control has its own label and a target at least 48 dp square`() =
        drawerTest {
            showDrawer()
            transport.tick(3_500)
            composeTestRule.waitForIdle()

            val minimum = with(composeTestRule.density) { 48.dp.toPx() }
            listOf(
                "Previous chapter",
                "Verse 1",
                "Pause",
                "Next chapter",
                "Switch Narrator",
                "Sleep Timer",
                "Bible Version Details",
                "Collapse audio controls",
            ).forEach { label ->
                val bounds = composeTestRule.onNodeWithContentDescription(label).fetchSemanticsNode().touchBoundsInRoot
                assertTrue(bounds.width >= minimum && bounds.height >= minimum, "$label is $bounds")
            }
        }

    @Test
    fun `the close button collapses the drawer and keeps playing`() =
        drawerTest {
            val viewModel = showDrawer()

            click("Collapse audio controls")

            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `a downward swipe collapses the drawer and keeps playing or paused`() =
        drawerTest {
            val viewModel = showDrawer()

            swipeDrawer { dragBy(handle, xDp = 0, yDp = 80) }
            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)

            viewModel.onAction(Action.Open)
            viewModel.onAction(Action.TogglePlayback)
            swipeDrawer { dragBy(handle, xDp = 0, yDp = 80) }
            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertFalse(transport.isAudible)
        }

    @Test
    fun `a downward swipe that starts on a button collapses the drawer without pressing it`() =
        drawerTest {
            val viewModel = showDrawer()
            val drawer = composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG).fetchSemanticsNode().boundsInRoot
            val pause = composeTestRule.onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot

            swipeDrawer { dragBy(pause.center - drawer.topLeft, xDp = 0, yDp = 60) }

            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `a drag that starts on the scrubber does not collapse the drawer`() =
        drawerTest {
            val viewModel = showDrawer()

            composeTestRule.onNodeWithContentDescription("Playback progress").performTouchInput {
                dragBy(center, xDp = 0, yDp = 100)
            }
            composeTestRule.waitForIdle()
            assertTrue(viewModel.state.value.isDrawerExpanded)

            composeTestRule.onNodeWithContentDescription("Playback progress").performTouchInput {
                dragBy(center, xDp = 20, yDp = 100)
            }
            composeTestRule.waitForIdle()
            assertTrue(viewModel.state.value.isDrawerExpanded)
        }

    @Test
    fun `a short, a sideways, and an upward drag do not collapse the drawer`() =
        drawerTest {
            val viewModel = showDrawer()

            swipeDrawer { dragBy(handle, xDp = 0, yDp = 30) }
            swipeDrawer { dragBy(handle, xDp = 100, yDp = 60) }
            swipeDrawer { dragBy(handle + Offset(0f, 80.dp.toPx()), xDp = 0, yDp = -80) }

            assertTrue(viewModel.state.value.isDrawerExpanded)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `a drawer too short for its controls scrolls to them, and collapses only from its top`() =
        drawerTest {
            val viewModel = showDrawer(maxHeight = 88.dp)
            val closeButton = composeTestRule.onNodeWithContentDescription("Collapse audio controls")
            closeButton.assertIsNotDisplayed()

            closeButton.performScrollTo().assertIsDisplayed()
            swipeDrawer { dragBy(handle, xDp = 0, yDp = 60) }
            assertTrue(viewModel.state.value.isDrawerExpanded)

            closeButton.performScrollTo()
            swipeDrawer { dragBy(handle, xDp = 0, yDp = 300) }
            composeTestRule.onNodeWithContentDescription("Playback progress").assertIsDisplayed()
            assertTrue(viewModel.state.value.isDrawerExpanded)
            swipeDrawer { dragBy(handle, xDp = 0, yDp = 60) }
            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `the drawer host reports the drawer's full height to a parent that asks for its intrinsic height`() =
        drawerTest {
            val viewModel = viewModel(audioMode = BibleReaderAudioMode.Drawer)
            viewModel.openOn(genesis1)
            composeTestRule.setContent {
                val state by viewModel.state.collectAsStateWithLifecycle()
                Column {
                    Box(modifier = Modifier.testTag("intrinsic").height(IntrinsicSize.Min)) {
                        ReaderAudioDrawerHost(state = { state }, isVisible = true, onAction = viewModel::onAction)
                    }
                    Box(modifier = Modifier.testTag("full")) {
                        ReaderAudioDrawer(state = state, onAction = viewModel::onAction)
                    }
                }
            }

            val fullHeight = composeTestRule.onNodeWithTag("full").getBoundsInRoot().height
            assertTrue(fullHeight > 88.dp, "the drawer is $fullHeight high")
            assertEquals(fullHeight, composeTestRule.onNodeWithTag("intrinsic").getBoundsInRoot().height)
        }

    @Test
    fun `the attribution dialog shows the narrator's full title and copyright`() =
        drawerTest {
            showDrawer()

            click("Bible Version Details")

            composeTestRule.onNodeWithText("Narrator a (Dramatized)").assertIsDisplayed()
            composeTestRule.onNodeWithText("Recording © 2011 Narrator a").assertIsDisplayed()
            composeTestRule.onNodeWithText("OK").performClick()
            composeTestRule.onNodeWithText("Recording © 2011 Narrator a").assertDoesNotExist()
        }

    @Test
    fun `the narrator sheet switches the narrator`() =
        drawerTest {
            val viewModel = showDrawer()

            click("Switch Narrator")
            composeTestRule.onNodeWithText("Narrator b").performClick()
            composeTestRule.waitForIdle()

            assertEquals("b", viewModel.active.recording?.id)
            assertTrue(viewModel.state.value.isDrawerExpanded)
        }

    @Test
    fun `the sleep timer menu arms the length chosen`() =
        drawerTest {
            val viewModel = showDrawer()

            click("Sleep Timer")
            composeTestRule.onNodeWithText("Off").assertIsSelected()
            composeTestRule.onNodeWithText("15 minutes").performClick()
            composeTestRule.waitForIdle()

            assertEquals(15.minutes, assertIs<Sleep.Armed>(viewModel.active.sleep).duration)
        }

    @Test
    fun `a failed lookup says so in the drawer until Play finds the audio`() =
        drawerTest {
            val viewModel = showDrawer()
            val held = listOf("a", "b").map { holdChapter(it, genesis2) }
            val errorText = "This request can"
            click("Next chapter")
            viewModel.followChapterRequests()
            composeTestRule.onNodeWithText(errorText, substring = true).assertDoesNotExist()

            held.forEach { it.completeExceptionally(IllegalStateException("offline")) }
            settle()
            composeTestRule.onNodeWithText(errorText, substring = true).assertIsDisplayed()

            chapter("a", genesis2)
            click("Play")
            settle()
            composeTestRule.onNodeWithText(errorText, substring = true).assertDoesNotExist()
            assertEquals(genesis2, transport.plays.last().reference)
        }

    @Test
    fun `the drawer draws nothing for a Lyrics session`() =
        drawerTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            composeTestRule.setContent {
                val state by viewModel.state.collectAsStateWithLifecycle()
                ReaderAudioDrawer(state = state, onAction = viewModel::onAction)
            }

            composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG).assertDoesNotExist()
        }

    @Test
    fun `shouldCollapseDrawer needs a mostly downward drag past the threshold from outside the scrubber`() {
        val scrubber = Rect(left = 10f, top = 20f, right = 200f, bottom = 60f)
        val outside = Offset(50f, 10f)

        fun shouldCollapse(
            start: Offset,
            x: Float,
            y: Float,
        ) = shouldCollapseDrawer(start, Offset(x, y), scrubber, thresholdPx = 40f)

        assertTrue(shouldCollapse(outside, 0f, 40f))
        assertTrue(shouldCollapse(outside, 39f, 40f))
        assertTrue(shouldCollapse(outside, -39f, 40f))
        assertTrue(shouldCollapse(Offset(50f, 60f), 0f, 40f))
        assertFalse(shouldCollapse(outside, 0f, 39.9f))
        assertFalse(shouldCollapse(outside, 40f, 40f))
        assertFalse(shouldCollapse(outside, -41f, 40f))
        assertFalse(shouldCollapse(outside, 0f, -40f))
        assertFalse(shouldCollapse(Offset(10f, 20f), 0f, 100f))
        assertFalse(shouldCollapse(Offset(100f, 40f), 0f, 100f))
    }
}
