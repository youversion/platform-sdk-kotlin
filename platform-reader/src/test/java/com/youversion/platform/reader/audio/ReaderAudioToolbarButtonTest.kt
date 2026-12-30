package com.youversion.platform.reader.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.youversion.platform.reader.components.turnOnReducedMotion
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val COLLAPSE = "Collapse audio controls"
private const val EXPAND = "Expand audio controls"

/** Lets infinite animations run, which Compose tests otherwise stop. A test that shows one drives the clock itself. */
private object RunInfiniteAnimations : InfiniteAnimationPolicy {
    override suspend fun <R> onInfiniteOperation(block: suspend () -> R): R = block()
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class ReaderAudioToolbarButtonTest {
    @get:Rule
    val composeTestRule = createComposeRule(effectContext = RunInfiniteAnimations)

    private lateinit var view: View
    private var clickCount = 0
    private var toggleCount = 0
    private var playButtonState by mutableStateOf(PlayButtonState.Enabled)
    private var showsPause by mutableStateOf(false)
    private var progressFraction by mutableFloatStateOf(0f)

    private fun showButton(
        isDrawerActive: Boolean = false,
        isDrawerExpanded: Boolean = false,
        onTogglePlayback: (() -> Unit)? = { toggleCount++ },
    ) {
        composeTestRule.setContent {
            view = LocalView.current
            Box(modifier = Modifier.background(Color.White)) {
                ReaderAudioToolbarButton(
                    playButtonState = playButtonState,
                    onClick = { clickCount++ },
                    isDrawerActive = isDrawerActive,
                    isDrawerExpanded = isDrawerExpanded,
                    showsPause = showsPause,
                    progressFraction = progressFraction,
                    onTogglePlayback = onTogglePlayback,
                )
            }
        }
    }

    private fun button(label: String) = composeTestRule.onNodeWithContentDescription(label)

    private fun hasState(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private fun customActions(label: String) =
        button(label).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)

    private fun drawn(): Bitmap =
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    /** How light the progress ring is at [degrees], clockwise from its top. */
    private fun ringLuminance(
        label: String,
        degrees: Double,
    ): Float {
        val center = button(label).fetchSemanticsNode().boundsInRoot.center
        val radius = with(composeTestRule.density) { 17.dp.toPx() }
        val radians = Math.toRadians(degrees - 90)
        val x = (center.x + radius * cos(radians)).toInt()
        val y = (center.y + radius * sin(radians)).toInt()
        return Color(drawn().getPixel(x, y)).luminance()
    }

    private fun darkest(bounds: Rect): Float {
        val bitmap = drawn()
        return (bounds.left.toInt() until bounds.right.toInt()).minOf { x ->
            (bounds.top.toInt() until bounds.bottom.toInt()).minOf { y -> Color(bitmap.getPixel(x, y)).luminance() }
        }
    }

    private fun barPixels(): IntArray {
        val bounds =
            composeTestRule
                .onNodeWithTag(READER_AUDIO_PLAYING_BARS_TAG, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val width = bounds.width.toInt()
        val height = bounds.height.toInt()
        return IntArray(width * height).also {
            drawn().getPixels(it, 0, width, bounds.left.toInt(), bounds.top.toInt(), width, height)
        }
    }

    private fun advanceFrames(count: Int) {
        repeat(count) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun `disabled Play is announced as loading, looks gray, and ignores taps`() {
        showButton()
        val enabledDarkness = darkest(button("Play").fetchSemanticsNode().boundsInRoot)
        playButtonState = PlayButtonState.Disabled

        button("Play").assertIsNotEnabled().assert(hasState("Loading"))
        button("Play").performClick()

        assertEquals(0, clickCount)
        assertTrue(darkest(button("Play").fetchSemanticsNode().boundsInRoot) > enabledDarkness + 0.1f)
    }

    @Test
    fun `a button that is fading out ignores taps and is not announced as loading`() {
        playButtonState = PlayButtonState.Hidden
        showButton()

        button("Play").assertIsNotEnabled().performClick()

        assertEquals(0, clickCount)
        assertNull(button("Play").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun `enabled Play opens audio from a target at least 48 dp square`() {
        showButton()

        button("Play").assertIsEnabled().performClick()

        assertEquals(1, clickCount)
        val bounds = button("Play").fetchSemanticsNode().touchBoundsInRoot
        val minimum = with(composeTestRule.density) { 48.dp.toPx() }
        assertTrue(bounds.width >= minimum && bounds.height >= minimum, "$bounds")
        assertNull(button("Play").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertNull(customActions("Play"))
    }

    @Test
    fun `with a drawer open the button names what a tap does and how far playback is`() {
        progressFraction = 0.45f
        showButton(isDrawerActive = true, isDrawerExpanded = true)

        button(COLLAPSE).assertIsEnabled().assert(hasState("45%")).performClick()

        assertEquals(1, clickCount)
    }

    @Test
    fun `a collapsed drawer offers to expand`() {
        showButton(isDrawerActive = true, isDrawerExpanded = false)

        button(EXPAND).assertIsEnabled().assert(hasState("0%"))
    }

    @Test
    fun `while a drawer's chapter loads the button is disabled and offers no playback action`() {
        playButtonState = PlayButtonState.Disabled
        showButton(isDrawerActive = true)

        button("Play").assertIsNotEnabled().assert(hasState("Loading"))
        assertNull(customActions("Play"))
    }

    @Test
    fun `with a drawer open TalkBack can play and pause`() {
        turnOnReducedMotion()
        showButton(isDrawerActive = true)

        val play = customActions(EXPAND)!!.single()
        assertEquals("Play", play.label)
        assertTrue(play.action())
        assertEquals(1, toggleCount)

        showsPause = true
        composeTestRule.waitForIdle()

        assertEquals("Pause", customActions(EXPAND)!!.single().label)
        assertEquals(0, clickCount)
    }

    @Test
    fun `without a playback callback there is no playback action`() {
        showButton(isDrawerActive = true, onTogglePlayback = null)

        assertNull(customActions(EXPAND))
    }

    @Test
    fun `the ring fills clockwise from the top over a lighter track`() {
        progressFraction = 0.5f
        showButton(isDrawerActive = true)

        assertTrue(ringLuminance(EXPAND, degrees = 90.0) < 0.1f)
        val track = ringLuminance(EXPAND, degrees = 270.0)
        assertTrue(track > 0.3f && track < 0.95f, "track is $track")
    }

    @Test
    fun `without a drawer there is no ring`() {
        progressFraction = 0.5f
        showButton()

        assertEquals(1f, ringLuminance("Play", degrees = 90.0), 0.01f)
    }

    @Test
    fun `progress moves smoothly`() {
        showButton(isDrawerActive = true)
        composeTestRule.mainClock.autoAdvance = false

        progressFraction = 0.5f
        advanceFrames(3)
        assertTrue(ringLuminance(EXPAND, degrees = 135.0) > 0.3f)

        composeTestRule.mainClock.advanceTimeBy(500)
        assertTrue(ringLuminance(EXPAND, degrees = 135.0) < 0.1f)
    }

    @Test
    fun `progress jumps with Reduce Motion on`() {
        turnOnReducedMotion()
        showButton(isDrawerActive = true)
        composeTestRule.mainClock.autoAdvance = false

        progressFraction = 0.5f
        advanceFrames(3)

        assertTrue(ringLuminance(EXPAND, degrees = 135.0) < 0.1f)
    }

    @Test
    fun `bars show while audio plays, and Play when it is paused`() {
        turnOnReducedMotion()
        showsPause = true
        showButton(isDrawerActive = true)
        val bars = composeTestRule.onNodeWithTag(READER_AUDIO_PLAYING_BARS_TAG, useUnmergedTree = true)
        bars.assertExists()

        showsPause = false

        bars.assertDoesNotExist()
    }

    @Test
    fun `the bars move while audio plays`() {
        composeTestRule.mainClock.autoAdvance = false
        showsPause = true
        showButton(isDrawerActive = true)
        advanceFrames(3)
        val before = barPixels()

        composeTestRule.mainClock.advanceTimeBy(200)

        assertFalse(before.contentEquals(barPixels()))
    }

    @Test
    fun `the bars hold still with Reduce Motion on`() {
        turnOnReducedMotion()
        composeTestRule.mainClock.autoAdvance = false
        showsPause = true
        showButton(isDrawerActive = true)
        advanceFrames(3)
        val before = barPixels()

        composeTestRule.mainClock.advanceTimeBy(200)

        assertTrue(before.distinct().size > 1, "no bars drawn")
        assertContentEquals(before, barPixels())
    }
}
