package com.youversion.platform.reader.sheets

import org.junit.Test
import kotlin.test.assertEquals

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
}
