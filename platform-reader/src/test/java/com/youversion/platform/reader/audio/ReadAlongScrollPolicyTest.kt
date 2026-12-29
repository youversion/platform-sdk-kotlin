package com.youversion.platform.reader.audio

import com.youversion.platform.reader.audio.ReadAlongScrollPolicy.Companion.isSpanVisible
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadAlongScrollPolicyTest {
    private val policy = ReadAlongScrollPolicy()

    private fun report(
        isVisible: Boolean,
        hasChangedTarget: Boolean = false,
        seekCount: Int = 0,
        isScrolling: Boolean = false,
    ): Boolean = policy.shouldReveal(isVisible, hasChangedTarget, seekCount, isScrolling)

    /** Has the reader drag the narrated verse out of view and let go. */
    private fun dragAway(seekCount: Int = 0) {
        policy.onUserDragStarted()
        report(isVisible = false, seekCount = seekCount)
        policy.onUserDragEnded()
    }

    @Test
    fun `a verse in view is not scrolled to`() {
        assertFalse(report(isVisible = true, hasChangedTarget = true))
        assertFalse(report(isVisible = true, seekCount = 1))
    }

    @Test
    fun `a new target out of view is scrolled to, once`() {
        report(isVisible = true, hasChangedTarget = true)

        assertTrue(report(isVisible = false, hasChangedTarget = true))
        assertFalse(report(isVisible = false))
    }

    @Test
    fun `the first report takes its seek count as the starting point, not as a seek`() {
        assertFalse(report(isVisible = false, seekCount = 7))
        assertEquals(7, policy.previousSeekCount)
        assertFalse(report(isVisible = false, seekCount = 7))
    }

    @Test
    fun `dragging the verse out of view stops following until the verse is back in view`() {
        report(isVisible = true)
        dragAway()

        assertTrue(policy.isSuspended)
        assertFalse(report(isVisible = false, hasChangedTarget = true))

        report(isVisible = true)
        assertFalse(policy.isSuspended)
        assertTrue(report(isVisible = false, hasChangedTarget = true))
    }

    @Test
    fun `a fling that carries the verse out of view after the drag stops following too`() {
        report(isVisible = true)
        policy.onUserDragStarted()
        policy.onUserDragEnded()

        assertFalse(report(isVisible = false, hasChangedTarget = true, isScrolling = true))
        assertFalse(report(isVisible = false, hasChangedTarget = true))
    }

    @Test
    fun `a drag that keeps the verse in view does not stop following`() {
        report(isVisible = true)
        policy.onUserDragStarted()
        report(isVisible = true, isScrolling = true)
        policy.onUserDragEnded()

        assertTrue(report(isVisible = false, hasChangedTarget = true))
    }

    @Test
    fun `a drag that starts while the verse is out of view stops following at once`() {
        report(isVisible = false)

        policy.onUserDragStarted()

        assertTrue(policy.isSuspended)
    }

    @Test
    fun `a drag before the session's first report does not stop following`() {
        policy.onUserDragStarted()
        policy.onUserDragEnded()

        assertFalse(policy.isSuspended)
        assertTrue(report(isVisible = false, hasChangedTarget = true))
    }

    @Test
    fun `an external scroll after the session started stops following until the verse is back or a seek`() {
        report(isVisible = true)

        policy.onExternalScroll()

        assertTrue(policy.isSuspended)
        assertFalse(report(isVisible = false, hasChangedTarget = true))

        report(isVisible = true)
        assertFalse(policy.isSuspended)
        policy.onExternalScroll()
        assertTrue(report(isVisible = false, seekCount = 1))
        assertFalse(policy.isSuspended)
    }

    @Test
    fun `an external scroll before the session's first report does not stop following`() {
        policy.onExternalScroll()

        assertFalse(policy.isSuspended)
        assertTrue(report(isVisible = false, hasChangedTarget = true))
    }

    @Test
    fun `suspendFollowing stops following even before the session's first report`() {
        policy.suspendFollowing()

        assertTrue(policy.isSuspended)
        assertFalse(report(isVisible = false, hasChangedTarget = true))

        report(isVisible = true)
        assertFalse(policy.isSuspended)
        policy.suspendFollowing()
        assertTrue(report(isVisible = false, seekCount = 1))
        assertFalse(policy.isSuspended)
    }

    @Test
    fun `a seek scrolls to the verse even after the reader scrolled away, and following resumes`() {
        report(isVisible = true)
        dragAway()

        assertTrue(report(isVisible = false, seekCount = 1))
        assertFalse(policy.isSuspended)
        assertTrue(report(isVisible = false, hasChangedTarget = true, seekCount = 1))
    }

    @Test
    fun `a seek wins over a drag in progress`() {
        report(isVisible = true)
        policy.onUserDragStarted()

        assertTrue(report(isVisible = false, seekCount = 1, isScrolling = true))
    }

    @Test
    fun `a new session follows again after the reader scrolled away in the last one`() {
        report(isVisible = true, seekCount = 3)
        policy.onUserDragStarted()
        report(isVisible = false, seekCount = 3)

        policy.resetSession()

        assertFalse(policy.isUserDragging)
        assertFalse(policy.isSuspended)
        assertFalse(policy.isLastMarkerVisible)
        assertNull(policy.previousSeekCount)
        assertTrue(report(isVisible = false, hasChangedTarget = true, seekCount = 4))
    }

    @Test
    fun `a verse is in view only when all of it is, give or take a pixel`() {
        assertTrue(isSpanVisible(0f, 100f, 0f, 100f))
        assertTrue(isSpanVisible(-1f, 50f, 0f, 100f))
        assertTrue(isSpanVisible(50f, 101f, 0f, 100f))
        assertFalse(isSpanVisible(-1.5f, 50f, 0f, 100f))
        assertFalse(isSpanVisible(50f, 101.5f, 0f, 100f))
        assertFalse(isSpanVisible(150f, 180f, 0f, 100f))
    }

    @Test
    fun `a verse taller than the viewport is in view while any of it is`() {
        assertTrue(isSpanVisible(-50f, 60f, 0f, 100f))
        assertTrue(isSpanVisible(99f, 300f, 0f, 100f))
        assertFalse(isSpanVisible(100f, 300f, 0f, 100f))
        assertFalse(isSpanVisible(-300f, 0f, 0f, 100f))
    }

    @Test
    fun `nothing is in view in a viewport with no height`() {
        assertFalse(isSpanVisible(0f, 0f, 0f, 0f))
        assertFalse(isSpanVisible(0f, 10f, 10f, 0f))
    }
}
