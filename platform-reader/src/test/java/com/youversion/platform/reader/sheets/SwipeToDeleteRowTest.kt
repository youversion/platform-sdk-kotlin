package com.youversion.platform.reader.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SwipeToDeleteRowTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var isEnabled by mutableStateOf(true)
    private var isKeptOpen by mutableStateOf(true)
    private var layoutDirection by mutableStateOf(LayoutDirection.Ltr)
    private var deletes = 0

    private fun renderRow(rowHeight: Int = 100) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    SwipeToDeleteRow(
                        label = "Delete",
                        isEnabled = isEnabled,
                        isKeptOpen = isKeptOpen,
                        onSwipeStart = {},
                        onDelete = { deletes++ },
                        modifier = Modifier.testTag("swipe_row"),
                    ) {
                        Box(Modifier.fillMaxWidth().height(rowHeight.dp).testTag("row"))
                    }
                }
            }
        }
    }

    private fun dp(value: Float): Float = with(composeTestRule.density) { value.dp.toPx() }

    private fun unclippedBounds(tag: String): Rect = unclippedBounds(composeTestRule.onNodeWithTag(tag))

    private fun unclippedBounds(node: SemanticsNodeInteraction): Rect =
        node.fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    private fun rowLeft(): Float =
        composeTestRule
            .onNodeWithTag("row")
            .fetchSemanticsNode()
            .positionInRoot.x

    @Test
    fun `a quick flick opens the row the whole way`() {
        renderRow()

        val touchSlop =
            composeTestRule
                .onRoot()
                .fetchSemanticsNode()
                .layoutInfo.viewConfiguration.touchSlop
        val travel = dp(SWIPE_ACTION_WIDTH / 2f - 10f)
        composeTestRule.onNodeWithTag("row").performTouchInput {
            down(center)
            moveBy(Offset(-touchSlop, 0f))
            repeat(5) { moveBy(Offset(-travel / 5f, 0f), delayMillis = 4) }
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(-dp(SWIPE_ACTION_WIDTH), rowLeft(), absoluteTolerance = 1f)
    }

    @Test
    fun `a drag past half way settles closed when the row is closed during it`() {
        renderRow()
        composeTestRule.onNodeWithTag("row").performTouchInput {
            down(center)
            moveBy(Offset(-dp(20f), 0f))
            moveBy(Offset(-dp(40f), 0f))
        }

        isKeptOpen = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("row").performTouchInput {
            moveBy(Offset(-dp(5f), 0f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(0f, rowLeft(), absoluteTolerance = 1f)
    }

    @Test
    fun `a drag past half way settles closed when the row is disabled during it`() {
        renderRow()
        composeTestRule.onNodeWithTag("row").performTouchInput {
            down(center)
            moveBy(Offset(-dp(20f), 0f))
            moveBy(Offset(-dp(40f), 0f))
        }

        isEnabled = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("row").performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertEquals(0f, rowLeft(), absoluteTolerance = 1f)
    }

    private fun touchSlop(): Float =
        composeTestRule
            .onRoot()
            .fetchSemanticsNode()
            .layoutInfo.viewConfiguration.touchSlop

    private fun closedLeftsAfter(gesture: TouchInjectionScope.() -> Unit): List<Float> {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("row").performTouchInput(gesture)
        val lefts =
            List(60) {
                composeTestRule.mainClock.advanceTimeByFrame()
                composeTestRule.waitForIdle()
                rowLeft()
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        return lefts
    }

    private fun flickToward(sign: Float): TouchInjectionScope.() -> Unit =
        {
            down(center)
            moveBy(Offset(sign * touchSlop(), 0f))
            moveBy(Offset(sign * dp(30f), 0f), delayMillis = 8)
            up()
        }

    private fun assertFlickAwayFromClosedStaysClosed(sign: Float) {
        renderRow()

        val lefts = closedLeftsAfter(flickToward(sign))

        assertTrue(lefts.all { abs(it) <= 0.5f }, "$lefts")
    }

    private fun assertFlungClosedRowStopsAtRest(sign: Float) {
        renderRow()
        composeTestRule.onNodeWithTag("row").performTouchInput { if (sign > 0f) swipeLeft() else swipeRight() }
        assertEquals(-sign * dp(SWIPE_ACTION_WIDTH), rowLeft(), absoluteTolerance = 1f)

        val lefts = closedLeftsAfter(flickToward(sign))

        assertTrue(lefts.all { it * sign <= 0.5f }, "$lefts")
        assertEquals(0f, lefts.last(), absoluteTolerance = 0.5f)
    }

    @Test
    fun `a closed row flicked the way it cannot open stays at rest`() {
        assertFlickAwayFromClosedStaysClosed(sign = 1f)
    }

    @Test
    fun `in a right-to-left layout a closed row flicked the way it cannot open stays at rest`() {
        layoutDirection = LayoutDirection.Rtl
        assertFlickAwayFromClosedStaysClosed(sign = -1f)
    }

    @Test
    fun `an open row flung closed stops at rest rather than swinging past it`() {
        assertFlungClosedRowStopsAtRest(sign = 1f)
    }

    @Test
    fun `in a right-to-left layout an open row flung closed stops at rest rather than swinging past it`() {
        layoutDirection = LayoutDirection.Rtl
        assertFlungClosedRowStopsAtRest(sign = -1f)
    }

    @Test
    fun `an open row closes when the layout direction changes`() {
        renderRow()
        composeTestRule.onNodeWithTag("row").performTouchInput { swipeLeft() }
        assertEquals(-dp(SWIPE_ACTION_WIDTH), rowLeft(), absoluteTolerance = 1f)

        layoutDirection = LayoutDirection.Rtl
        composeTestRule.waitForIdle()

        assertEquals(0f, rowLeft(), absoluteTolerance = 1f)
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        assertEquals(0, deletes)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a short row keeps its height, with Delete centered on it and its label hanging below`() {
        renderRow(rowHeight = 30)
        composeTestRule.onNodeWithTag("row").performTouchInput { swipeLeft() }

        val row = unclippedBounds("swipe_row")
        val button = unclippedBounds("saved_note_delete_action")
        val label = unclippedBounds(composeTestRule.onNodeWithText("Delete", useUnmergedTree = true))
        assertEquals(dp(30f), row.height, absoluteTolerance = 1f)
        assertEquals(dp(50f), button.height, absoluteTolerance = 1f)
        assertEquals(row.center.y, button.center.y, absoluteTolerance = 1f)
        assertEquals(button.bottom + dp(4f), label.top, absoluteTolerance = 1f)
        assertEquals(button.center.x, label.center.x, absoluteTolerance = 1f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at a large font scale the label grows below Delete without moving it`() {
        RuntimeEnvironment.setFontScale(2f)
        renderRow(rowHeight = 30)
        composeTestRule.onNodeWithTag("row").performTouchInput { swipeLeft() }

        val row = unclippedBounds("swipe_row")
        val button = unclippedBounds("saved_note_delete_action")
        val label = unclippedBounds(composeTestRule.onNodeWithText("Delete", useUnmergedTree = true))
        assertEquals(dp(30f), row.height, absoluteTolerance = 1f)
        assertEquals(row.center.y, button.center.y, absoluteTolerance = 1f)
        assertEquals(button.bottom + dp(4f), label.top, absoluteTolerance = 1f)
        assertTrue(label.height > dp(20f), "the label grows with the font: $label")
    }
}
