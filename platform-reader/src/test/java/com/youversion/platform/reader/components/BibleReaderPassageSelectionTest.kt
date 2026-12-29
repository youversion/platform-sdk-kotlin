package com.youversion.platform.reader.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.youversion.platform.reader.audio.PlayButtonState
import com.youversion.platform.reader.audio.ReaderAudioToolbarButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeScrollBehavior(
    override val state: PassageSelectionState,
) : PassageSelectionScrollBehavior {
    override val isPinned = false
    override val snapAnimationSpec: AnimationSpec<Float>? = null
    override val flingAnimationSpec: DecayAnimationSpec<Float>? = null
    override val nestedScrollConnection = object : NestedScrollConnection {}
}

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
class BibleReaderPassageSelectionTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `renders with book, chapter, and previous and next buttons`() {
        composeTestRule.setContent {
            BibleReaderPassageSelection(
                bookAndChapter = "Genesis 1",
                onReferenceClick = {},
                onPreviousChapter = {},
                onNextChapter = {},
            )
        }

        composeTestRule.onNodeWithText("Genesis 1").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Previous chapter").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Next chapter").assertIsDisplayed()
    }

    @Test
    fun `a long chapter name stays beside Play`() {
        composeTestRule.setContent {
            Box(modifier = Modifier.width(320.dp)) {
                BibleReaderPassageSelection(
                    bookAndChapter = "1 Thessalonians 1",
                    onReferenceClick = {},
                    onPreviousChapter = {},
                    onNextChapter = {},
                    onPlayAudio = {},
                )
            }
        }

        val title =
            composeTestRule
                .onNodeWithText("1 Thessalonians", substring = true, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val play =
            composeTestRule
                .onNodeWithContentDescription("Play", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val previous =
            composeTestRule
                .onNodeWithContentDescription("Previous chapter", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        assertTrue(title.left >= previous.right)
        assertTrue(title.right <= play.left)
    }

    @Test
    fun `Play shows only when audio is offered, and opens it`() {
        var onPlayAudio by mutableStateOf<(() -> Unit)?>(null)
        var playCount = 0
        composeTestRule.setContent {
            BibleReaderPassageSelection(
                bookAndChapter = "Genesis 1",
                onReferenceClick = {},
                onPreviousChapter = {},
                onNextChapter = {},
                onPlayAudio = onPlayAudio,
            )
        }

        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()

        onPlayAudio = { playCount++ }
        composeTestRule.onNodeWithContentDescription("Play").performClick()

        assertEquals(1, playCount)
        composeTestRule.onNodeWithContentDescription("Next chapter").assertIsDisplayed()
    }

    private var playButtonState by mutableStateOf(PlayButtonState.Enabled)
    private var referenceClickCount = 0

    private fun showWithAudio(scrollBehavior: PassageSelectionScrollBehavior? = null) {
        composeTestRule.setContent {
            BibleReaderPassageSelection(
                bookAndChapter = "Genesis 1",
                onReferenceClick = { referenceClickCount++ },
                onPreviousChapter = {},
                onNextChapter = {},
                scrollBehavior = scrollBehavior,
                audioButton = { ReaderAudioToolbarButton(playButtonState = playButtonState, onClick = {}) },
                showsAudioButton = playButtonState != PlayButtonState.Hidden,
            )
        }
    }

    private fun titleBounds() =
        composeTestRule.onNodeWithText("Genesis 1", useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun bounds(label: String) = composeTestRule.onNodeWithContentDescription(label).getUnclippedBoundsInRoot()

    private fun advanceFrames(count: Int) {
        repeat(count) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun `disabling Play for a pending lookup moves nothing`() {
        showWithAudio()
        val title = titleBounds()
        val play = bounds("Play")
        val next = bounds("Next chapter")

        playButtonState = PlayButtonState.Disabled

        composeTestRule.onNodeWithContentDescription("Play").assertIsNotEnabled()
        assertEquals(title, titleBounds())
        assertEquals(play, bounds("Play"))
        assertEquals(next, bounds("Next chapter"))
    }

    @Test
    fun `a tap on disabled Play does not open the chapter picker, and a tap beside it does`() {
        playButtonState = PlayButtonState.Disabled
        showWithAudio()

        composeTestRule.onNodeWithContentDescription("Play").performClick()
        assertEquals(0, referenceClickCount)

        composeTestRule.onNodeWithText("Genesis 1").performClick()
        assertEquals(1, referenceClickCount)
    }

    @Test
    fun `Play fading out gives its space back to the chapter picker smoothly`() {
        showWithAudio()
        val narrow = titleBounds()
        val next = bounds("Next chapter")
        composeTestRule.mainClock.autoAdvance = false

        playButtonState = PlayButtonState.Hidden
        advanceFrames(6)

        val between = titleBounds()
        assertTrue(between.width > narrow.width + 1.dp && between.width < narrow.width + 95.dp, "$between")
        composeTestRule.onNodeWithContentDescription("Play").assertIsNotEnabled()
        assertEquals(next, bounds("Next chapter"))

        composeTestRule.mainClock.autoAdvance = true

        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
        assertEquals(narrow.width.value + 96f, titleBounds().width.value, 0.5f)
        assertEquals(next, bounds("Next chapter"))
    }

    @Test
    fun `with Reduce Motion on Play hides and gives its space back at once`() {
        turnOnReducedMotion()
        showWithAudio()
        val narrow = titleBounds()
        composeTestRule.mainClock.autoAdvance = false

        playButtonState = PlayButtonState.Hidden
        advanceFrames(3)

        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
        assertEquals(narrow.width.value + 96f, titleBounds().width.value, 0.5f)
    }

    @Test
    fun `Play is not offered while scrolling has faded the toolbar out`() {
        val state =
            PassageSelectionState(
                initialHeightOffsetLimit = -100f,
                initialHeightOffset = -95f,
                initialContentOffset = 0f,
            )
        showWithAudio(scrollBehavior = FakeScrollBehavior(state))

        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
    }

    @Test
    fun `reference, previous chapter, and next chapter all trigger their respective onClicks`() {
        var referenceClicked = false
        var previousChapterClicked = false
        var nextChapterClicked = false
        composeTestRule.setContent {
            BibleReaderPassageSelection(
                bookAndChapter = "Genesis 1",
                onReferenceClick = { referenceClicked = true },
                onPreviousChapter = { previousChapterClicked = true },
                onNextChapter = { nextChapterClicked = true },
            )
        }

        composeTestRule.onNodeWithText("Genesis 1").performClick()
        assertTrue(referenceClicked)

        composeTestRule.onNodeWithContentDescription("Previous chapter").performClick()
        assertTrue(previousChapterClicked)

        composeTestRule.onNodeWithContentDescription("Next chapter").performClick()
        assertTrue(nextChapterClicked)
    }

    @Test
    fun `buttons are disabled when alpha is at or below threshold`() {
        val state =
            PassageSelectionState(
                initialHeightOffsetLimit = -100f,
                initialHeightOffset = -90f,
                initialContentOffset = 0f,
            )
        composeTestRule.setContent {
            BibleReaderPassageSelection(
                bookAndChapter = "Genesis 1",
                onReferenceClick = {},
                onPreviousChapter = {},
                onNextChapter = {},
                scrollBehavior = FakeScrollBehavior(state),
            )
        }

        composeTestRule.onNodeWithContentDescription("Previous chapter").assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription("Next chapter").assertIsNotEnabled()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "xxhdpi")
    fun `previous and next arrows point outward in RTL`() {
        lateinit var view: View
        composeTestRule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                BibleReaderPassageSelection(
                    bookAndChapter = "Genesis 1",
                    onReferenceClick = {},
                    onPreviousChapter = {},
                    onNextChapter = {},
                )
            }
        }

        assertTrue(view.isArrowPointingRight(composeTestRule.onNodeWithContentDescription("Previous chapter")))
        assertFalse(view.isArrowPointingRight(composeTestRule.onNodeWithContentDescription("Next chapter")))
    }

    // A chevron's tip is the only ink on its middle row, so the side it falls on is the way it points.
    private fun View.isArrowPointingRight(node: SemanticsNodeInteraction): Boolean {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val y = bounds.center.y.toInt()
        val backgroundColor = bitmap.getPixel(bounds.left.toInt(), y)
        val inkColumns =
            (bounds.left.toInt() until bounds.right.toInt()).filter {
                bitmap.getPixel(it, y) !=
                    backgroundColor
            }
        assertTrue(inkColumns.isNotEmpty(), "no arrow drawn")
        return inkColumns.average() > bounds.center.x
    }
}
