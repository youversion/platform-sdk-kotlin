package com.youversion.platform.reader.sheets

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.IntOffset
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
    private val scrollState = ScrollState(initial = 0)
    private var rowHeight by mutableStateOf(1000)
    private var viewportHeight by mutableStateOf(300)
    private var viewportTop by mutableStateOf(0)

    @Composable
    private fun DeletableRow(
        height: Int,
        modifier: Modifier = Modifier,
    ) {
        SwipeToDeleteRow(
            label = "Delete",
            isEnabled = isEnabled,
            isKeptOpen = isKeptOpen,
            onSwipeStart = {},
            onDelete = { deletes++ },
            modifier = modifier.testTag("swipe_row"),
        ) {
            Box(Modifier.fillMaxWidth().height(height.dp).testTag("row"))
        }
    }

    private fun renderRow(height: Int = 100) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    DeletableRow(height)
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
        renderRow(height = 30)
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
        renderRow(height = 30)
        composeTestRule.onNodeWithTag("row").performTouchInput { swipeLeft() }

        val row = unclippedBounds("swipe_row")
        val button = unclippedBounds("saved_note_delete_action")
        val label = unclippedBounds(composeTestRule.onNodeWithText("Delete", useUnmergedTree = true))
        assertEquals(dp(30f), row.height, absoluteTolerance = 1f)
        assertEquals(row.center.y, button.center.y, absoluteTolerance = 1f)
        assertEquals(button.bottom + dp(4f), label.top, absoluteTolerance = 1f)
        assertTrue(label.height > dp(20f), "the label grows with the font: $label")
    }

    /** The row with 100dp above and below it, scrolling in a viewport [viewportHeight] dp tall. */
    private fun renderRowInViewport() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .offset { IntOffset(0, viewportTop.dp.roundToPx()) }
                                .height(viewportHeight.dp)
                                .testTag("viewport")
                                .verticalScroll(scrollState)
                                .padding(vertical = 100.dp),
                        ) {
                            DeletableRow(rowHeight)
                        }
                    }
                }
            }
        }
    }

    private fun scrollTo(offset: Float) {
        composeTestRule.runOnIdle { scrollState.dispatchRawDelta(dp(offset) - scrollState.value) }
        composeTestRule.waitForIdle()
    }

    private fun swipeOpen() {
        composeTestRule.onNodeWithTag("row").performTouchInput {
            if (layoutDirection == LayoutDirection.Ltr) swipeLeft() else swipeRight()
        }
        assertEquals(dp(SWIPE_ACTION_WIDTH), abs(rowLeft()), absoluteTolerance = 1f)
    }

    private fun button(): Rect = unclippedBounds("saved_note_delete_action")

    private fun shownButton(): Rect =
        composeTestRule.onNodeWithTag("saved_note_delete_action").fetchSemanticsNode().boundsInRoot

    private fun visibleRow(): Rect =
        unclippedBounds("swipe_row")
            .intersect(unclippedBounds("viewport"))
            .intersect(unclippedBounds(composeTestRule.onRoot()))

    private fun assertDeleteCenteredOnVisibleRow(message: String) {
        composeTestRule.waitForIdle()
        assertEquals(visibleRow().center.y, button().center.y, absoluteTolerance = 1f, message)
    }

    private fun assertDeletesWhenTapped() {
        val deletesBefore = deletes
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        assertEquals(deletesBefore + 1, deletes)
    }

    @Test
    fun `Delete stays centered on the part of a tall row that shows as it scrolls`() {
        renderRowInViewport()
        swipeOpen()

        assertDeleteCenteredOnVisibleRow("cut off at the bottom")
        assertDeletesWhenTapped()
        scrollTo(400f)
        assertDeleteCenteredOnVisibleRow("cut off at both ends")
        assertDeletesWhenTapped()
        scrollTo(900f)
        assertDeleteCenteredOnVisibleRow("cut off at the top")
        assertDeletesWhenTapped()
    }

    @Test
    fun `in a right-to-left layout Delete is centered on the part of a tall row that shows`() {
        layoutDirection = LayoutDirection.Rtl
        renderRowInViewport()
        scrollTo(400f)
        swipeOpen()

        assertDeleteCenteredOnVisibleRow("cut off at both ends")
        assertEquals(dp(SWIPE_ACTION_WIDTH / 2f), button().center.x, absoluteTolerance = 1f)
        assertDeletesWhenTapped()
    }

    @Test
    fun `Delete stays in sight on a short row cut off at its top`() {
        rowHeight = 100
        viewportHeight = 150
        renderRowInViewport()
        scrollTo(140f)
        swipeOpen()

        val visible = visibleRow()
        assertEquals(dp(60f), visible.height, absoluteTolerance = 1f)
        assertTrue(button().top >= visible.top - 1f && button().bottom <= visible.bottom, "${button()} $visible")
        assertDeletesWhenTapped()
    }

    @Test
    fun `Delete follows the part of an open row that shows as the row or its viewport changes`() {
        renderRowInViewport()
        scrollTo(400f)
        swipeOpen()

        viewportHeight = 200
        assertDeleteCenteredOnVisibleRow("a shorter viewport")
        viewportTop = 350
        assertDeleteCenteredOnVisibleRow("a viewport moved part way below the window")
        assertTrue(visibleRow().bottom < unclippedBounds("viewport").bottom - 1f, "the window cuts the viewport off")
        assertDeletesWhenTapped()
        viewportTop = 0
        rowHeight = 400
        assertDeleteCenteredOnVisibleRow("a shorter row")
        assertDeletesWhenTapped()
    }

    @Test
    fun `Delete holds its place in the viewport on every frame of a scroll that closes the row`() {
        renderRowInViewport()
        scrollTo(400f)
        swipeOpen()
        val restingCenter = shownButton().center.y
        composeTestRule.mainClock.autoAdvance = false

        isKeptOpen = false
        val shownCenters =
            List(20) {
                composeTestRule.runOnUiThread { scrollState.dispatchRawDelta(dp(10f)) }
                composeTestRule.mainClock.advanceTimeByFrame()
                shownButton()
            }.filterNot { it.isEmpty }.map { it.center.y }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(0f, rowLeft(), absoluteTolerance = 1f)
        assertTrue(shownCenters.size >= 5, "Delete left at once: $shownCenters")
        assertTrue(shownCenters.all { abs(it - restingCenter) <= 1f }, "$restingCenter $shownCenters")
    }

    /** Asserts on the top of Delete, which is its center while it is scaled down to nothing. */
    private fun assertHiddenDeleteCenteredOnWholeRow() {
        composeTestRule.waitForIdle()
        assertEquals(unclippedBounds("swipe_row").center.y, button().top, absoluteTolerance = 1f)
    }

    @Test
    fun `Delete rests at the center of the whole row until the row opens and once it has closed`() {
        renderRowInViewport()
        scrollTo(400f)
        assertHiddenDeleteCenteredOnWholeRow()

        swipeOpen()
        assertDeleteCenteredOnVisibleRow("open")
        isKeptOpen = false

        assertHiddenDeleteCenteredOnWholeRow()
    }

    @Test
    fun `scrolling places Delete again only while it can be seen`() {
        var isActionVisible by mutableStateOf(false)
        var placements = 0
        composeTestRule.setContent {
            Box(Modifier.height(300.dp).verticalScroll(scrollState)) {
                Box(
                    Modifier.fillMaxWidth().height(1000.dp).centeredOnVisiblePart {
                        placements++
                        isActionVisible
                    },
                )
            }
        }
        composeTestRule.waitForIdle()

        val hiddenPlacements = placements
        scrollTo(100f)
        assertEquals(hiddenPlacements, placements)
        isActionVisible = true
        composeTestRule.waitForIdle()
        val visiblePlacements = placements
        scrollTo(200f)
        assertTrue(placements > visiblePlacements, "Delete follows the scroll while it can be seen")
    }

    @Test
    fun `Delete is centered on the part of a tall row that shows from the first frame it can be seen`() {
        renderRowInViewport()
        scrollTo(400f)
        composeTestRule.mainClock.autoAdvance = false
        val shownButtons = mutableListOf<Rect>()
        val advanceFrame = {
            composeTestRule.mainClock.advanceTimeByFrame()
            shownButton().takeUnless { it.isEmpty }?.let { shownButtons += it }
        }

        composeTestRule.onNodeWithTag("row").performTouchInput {
            down(center)
            moveBy(Offset(-touchSlop(), 0f))
        }
        repeat(10) {
            composeTestRule.onNodeWithTag("row").performTouchInput { moveBy(Offset(-dp(6f), 0f)) }
            advanceFrame()
        }
        composeTestRule.onNodeWithTag("row").performTouchInput { up() }
        repeat(30) { advanceFrame() }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(-dp(SWIPE_ACTION_WIDTH), rowLeft(), absoluteTolerance = 1f)
        assertTrue(shownButtons.first().height < dp(5f), "Delete is seen as it starts to grow: $shownButtons")
        assertTrue(shownButtons.all { abs(it.center.y - visibleRow().center.y) <= 1f }, "$shownButtons")
    }

    @Test
    fun `Delete stays centered on the part that shows when a row aligned by its baseline is measured again`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(Modifier.testTag("viewport").verticalScroll(scrollState)) {
                    Row { DeletableRow(rowHeight, Modifier.alignByBaseline()) }
                }
            }
        }
        swipeOpen()

        rowHeight = 900

        assertDeleteCenteredOnVisibleRow("a shorter row")
        assertDeletesWhenTapped()
    }
}
