package com.youversion.platform.reader.sheets

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NoteSwipeToDeleteTest {
    @Test
    fun `dragging toward the start follows the finger up to the open width`() {
        assertEquals(-30f, swipeDragOffset(start = 0f, translation = -30f, direction = -1f))
        assertEquals(-70f, swipeDragOffset(start = 0f, translation = -70f, direction = -1f))
        assertEquals(30f, swipeDragOffset(start = 0f, translation = 30f, direction = 1f))
    }

    @Test
    fun `dragging back past rest stays at rest`() {
        assertEquals(0f, swipeDragOffset(start = 0f, translation = 40f, direction = -1f))
        assertEquals(0f, swipeDragOffset(start = -70f, translation = 90f, direction = -1f))
        assertEquals(0f, swipeDragOffset(start = 0f, translation = -40f, direction = 1f))
    }

    @Test
    fun `dragging past the open width stretches like a rubber band`() {
        val stretched = swipeDragOffset(start = -70f, translation = -85f, direction = -1f)

        assertEquals(-70f - (1f - 1f / (85f * 0.55f / 50f + 1f)) * 50f, stretched, absoluteTolerance = 0.001f)
        assertEquals(-94.16f, stretched, absoluteTolerance = 0.01f)
        assertEquals(-stretched, swipeDragOffset(start = 70f, translation = 85f, direction = 1f))
    }

    @Test
    fun `a fling toward the start opens the row and one back closes it, whatever the offset`() {
        assertEquals(-70f, swipeRestOffset(offset = -5f, velocity = -501f, direction = -1f))
        assertEquals(0f, swipeRestOffset(offset = -65f, velocity = 501f, direction = -1f))
        assertEquals(70f, swipeRestOffset(offset = 5f, velocity = 501f, direction = 1f))
        assertEquals(0f, swipeRestOffset(offset = 65f, velocity = -501f, direction = 1f))
    }

    @Test
    fun `a slow release opens the row only past half the open width`() {
        assertEquals(-70f, swipeRestOffset(offset = -36f, velocity = 500f, direction = -1f))
        assertEquals(0f, swipeRestOffset(offset = -35f, velocity = -500f, direction = -1f))
        assertEquals(70f, swipeRestOffset(offset = 36f, velocity = 0f, direction = 1f))
    }

    @Test
    fun `a spring to rest never swings past closed away from the reading start`() {
        assertEquals(-30f, swipeSpringOffset(value = -30f, direction = -1f))
        assertEquals(0f, swipeSpringOffset(value = 12f, direction = -1f))
        assertEquals(30f, swipeSpringOffset(value = 30f, direction = 1f))
        assertEquals(0f, swipeSpringOffset(value = -12f, direction = 1f))
        assertEquals(0f, swipeSpringOffset(value = 0f, direction = 1f))
    }

    @Test
    fun `the Delete button grows from half the open width to full size once open`() {
        assertEquals(0f, swipeActionScale(0f))
        assertEquals(0f, swipeActionScale(35f))
        assertEquals(0.5f, swipeActionScale(52.5f))
        assertEquals(1f, swipeActionScale(70f))
        assertEquals(1f + 18f / 180f, swipeActionScale(88f), absoluteTolerance = 0.0001f)
    }

    @Test
    fun `the Delete button shifts inward by half the overdrag`() {
        assertEquals(0f, swipeActionShift(50f))
        assertEquals(0f, swipeActionShift(70f))
        assertEquals(10f, swipeActionShift(90f))
    }

    private fun assertActionCenter(
        expected: Dp,
        rowHeight: Dp,
        visible: Pair<Dp, Dp>,
    ) {
        val center = swipeActionCenter(rowHeight, visible.first, visible.second, labelHeight = 16.dp)

        assertEquals(expected.value, center.value, absoluteTolerance = 0.001f, "$rowHeight row showing $visible")
    }

    @Test
    fun `the Delete button is centered on a row that shows whole, however short`() {
        listOf(30.dp, 50.dp, 60.dp, 80.dp, 100.dp, 1000.dp).forEach { rowHeight ->
            assertActionCenter(rowHeight / 2, rowHeight, visible = 0.dp to rowHeight)
        }
    }

    @Test
    fun `the Delete button is centered on the part of a cut-off row that shows`() {
        assertActionCenter(150.dp, rowHeight = 1000.dp, visible = 0.dp to 300.dp)
        assertActionCenter(550.dp, rowHeight = 1000.dp, visible = 400.dp to 700.dp)
        assertActionCenter(850.dp, rowHeight = 1000.dp, visible = 700.dp to 1000.dp)
    }

    @Test
    fun `at a row's end its Delete button moves up to keep the label in the row, but not out of sight`() {
        assertActionCenter(955.dp, rowHeight = 1000.dp, visible = 920.dp to 1000.dp)
        assertActionCenter(965.dp, rowHeight = 1000.dp, visible = 940.dp to 1000.dp)
    }

    @Test
    fun `the Delete button stays in its row when too little of the row shows for it, or none`() {
        assertActionCenter(25.dp, rowHeight = 1000.dp, visible = 0.dp to 10.dp)
        assertActionCenter(975.dp, rowHeight = 1000.dp, visible = 990.dp to 1000.dp)
        assertActionCenter(975.dp, rowHeight = 1000.dp, visible = 1200.dp to 1000.dp)
        assertActionCenter(25.dp, rowHeight = 1000.dp, visible = 0.dp to (-200).dp)
        assertActionCenter(15.dp, rowHeight = 30.dp, visible = 20.dp to 30.dp)
    }

    @Test
    fun `the Delete button does not jump as a row scrolls out of sight and back`() {
        listOf(30.dp, 60.dp, 80.dp, 100.dp, 300.dp, 1000.dp).forEach { rowHeight ->
            val centers =
                (-300..rowHeight.value.toInt()).map { viewportTop ->
                    swipeActionCenter(
                        rowHeight,
                        visibleTop = maxOf(viewportTop.dp, 0.dp),
                        visibleBottom = minOf(viewportTop.dp + 300.dp, rowHeight),
                        labelHeight = 16.dp,
                    )
                }
            assertTrue(
                centers.zipWithNext().all { (a, b) -> b >= a && b - a <= 1.dp },
                "$rowHeight row: $centers",
            )
        }
    }
}
