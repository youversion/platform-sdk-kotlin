package com.youversion.platform.ui.views.card

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class BibleCardAudioOptionsTests {
    private val onStarted: () -> Unit = {}
    private val onStopped: () -> Unit = {}

    private fun custom(
        buttonBackgroundColor: Color? = Color.Red,
        buttonForegroundColor: Color? = Color.Black,
        progressColor: Color? = Color.Yellow,
        progressTrackColor: Color? = Color.Gray,
        onPlaybackStarted: (() -> Unit)? = onStarted,
        onPlaybackStopped: (() -> Unit)? = onStopped,
    ): BibleCardAudioOptions =
        BibleCardAudioOptions(
            buttonBackgroundColor = buttonBackgroundColor,
            buttonForegroundColor = buttonForegroundColor,
            progressColor = progressColor,
            progressTrackColor = progressTrackColor,
            onPlaybackStarted = onPlaybackStarted,
            onPlaybackStopped = onPlaybackStopped,
        )

    @Test
    fun `defaults leave every color and callback unset`() {
        val options = BibleCardAudioOptions()

        assertNull(options.buttonBackgroundColor)
        assertNull(options.buttonForegroundColor)
        assertNull(options.progressColor)
        assertNull(options.progressTrackColor)
        assertNull(options.onPlaybackStarted)
        assertNull(options.onPlaybackStopped)
        assertEquals(BibleCardAudioOptions(), options)
        assertEquals(BibleCardAudioOptions().hashCode(), options.hashCode())
    }

    @Test
    fun `options with the same values are equal`() {
        assertEquals(custom(), custom())
        assertEquals(custom().hashCode(), custom().hashCode())
        val options = custom()
        assertEquals(options, options)
    }

    @Test
    fun `options differing in any value are not equal`() {
        val other: () -> Unit = {}

        assertNotEquals(custom(), custom(buttonBackgroundColor = null))
        assertNotEquals(custom(), custom(buttonForegroundColor = Color.White))
        assertNotEquals(custom(), custom(progressColor = null))
        assertNotEquals(custom(), custom(progressTrackColor = Color.White))
        assertNotEquals(custom(), custom(onPlaybackStarted = other))
        assertNotEquals(custom(), custom(onPlaybackStopped = null))
        assertNotEquals<Any>(custom(), "options")
    }

    @Test
    fun `toString names every value`() {
        val text = custom(onPlaybackStarted = null, onPlaybackStopped = null).toString()

        assertEquals(
            "BibleCardAudioOptions(buttonBackgroundColor=${Color.Red}, buttonForegroundColor=${Color.Black}, " +
                "progressColor=${Color.Yellow}, progressTrackColor=${Color.Gray}, onPlaybackStarted=null, " +
                "onPlaybackStopped=null)",
            text,
        )
    }
}
