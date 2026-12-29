package com.youversion.platform.reader.audio

/**
 * Decides when Read Along scrolls the reader to the narrated verse.
 *
 * It scrolls when the narration moves to a verse out of view, and stays out of the way once the reader scrolls that
 * verse out of view themselves. Following resumes when the verse is back in view, or when the listener seeks.
 */
internal class ReadAlongScrollPolicy {
    /** Whether a finger is dragging the text. */
    var isUserDragging: Boolean = false
        private set

    /** Whether the reader scrolled away from the narrated verse, so the text no longer follows it. */
    var isSuspended: Boolean = false
        private set

    /** The seek count last reported, or `null` before the session's first report. */
    var previousSeekCount: Int? = null
        private set

    /** Whether the narrated verse was in view when last reported. */
    var isLastMarkerVisible: Boolean = false
        private set

    /** Forgets everything, for a new session or chapter. */
    fun resetSession() {
        isUserDragging = false
        isSuspended = false
        previousSeekCount = null
        isLastMarkerVisible = false
    }

    /**
     * Stops following at once, including at the start of a session, such as when a search jump opened this chapter.
     * Following resumes when the narrated verse is back in view or the listener seeks.
     */
    fun suspendFollowing() {
        isSuspended = true
    }

    /** A drag of the text started. It suspends following when the narrated verse is already out of view. */
    fun onUserDragStarted() {
        isUserDragging = true
        if (previousSeekCount != null && !isLastMarkerVisible) isSuspended = true
    }

    /** The drag of the text ended. */
    fun onUserDragEnded() {
        isUserDragging = false
    }

    /**
     * The reader jumped away from the narrated verse without a drag, as when a search result in the same chapter is
     * opened. Following stays suspended until the verse is back in view or the listener seeks.
     */
    fun onExternalScroll() {
        if (previousSeekCount != null) isSuspended = true
    }

    /**
     * Whether to scroll to the narrated verse now.
     *
     * @param isVisible Whether the verse is in view, as [isSpanVisible] defines it.
     * @param hasChangedTarget Whether there is a new reason to show the verse, such as the narration reaching it or the
     *     drawer covering it.
     * @param seekCount How many times the listener has moved playback. A change since the last call is a seek.
     * @param isScrolling Whether the text is moving for any reason other than Read Along itself.
     */
    fun shouldReveal(
        isVisible: Boolean,
        hasChangedTarget: Boolean,
        seekCount: Int,
        isScrolling: Boolean,
    ): Boolean {
        val hasSeeked = previousSeekCount?.let { it != seekCount } == true
        previousSeekCount = seekCount
        isLastMarkerVisible = isVisible
        if (hasSeeked || isVisible) {
            isSuspended = false
        } else if (isUserDragging || isScrolling) {
            isSuspended = true
        }
        return !isVisible && !isSuspended && (hasSeeked || hasChangedTarget)
    }

    companion object {
        /** How far, in pixels, a verse may pass the viewport's edge and still count as in view, to absorb rounding. */
        private const val EDGE_TOLERANCE_PX = 1f

        /**
         * Whether a verse from [spanTop] to [spanBottom] is in view: all of it, or, when it is taller than the
         * viewport, any part of it.
         */
        fun isSpanVisible(
            spanTop: Float,
            spanBottom: Float,
            viewportTop: Float,
            viewportBottom: Float,
        ): Boolean {
            val viewportHeight = viewportBottom - viewportTop
            return when {
                viewportHeight <= 0f -> {
                    false
                }

                spanBottom - spanTop > viewportHeight -> {
                    spanBottom > viewportTop && spanTop < viewportBottom
                }

                else -> {
                    spanTop >= viewportTop - EDGE_TOLERANCE_PX && spanBottom <= viewportBottom + EDGE_TOLERANCE_PX
                }
            }
        }
    }
}
