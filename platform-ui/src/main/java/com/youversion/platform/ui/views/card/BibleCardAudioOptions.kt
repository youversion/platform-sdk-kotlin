package com.youversion.platform.ui.views.card

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Turns on a [BibleCard]'s Play and Pause button and styles it.
 *
 * The button appears only when a recording of the card's Bible version has audio and verse timings for the whole
 * passage. A whole chapter has no button. While audio plays, a ring around the button shows progress.
 *
 * @property buttonBackgroundColor The button's fill. `null` matches the version picker's fill.
 * @property buttonForegroundColor The Play and Pause icon's color. `null` is white over a custom
 *     [buttonBackgroundColor], and otherwise matches the version picker's text.
 * @property progressColor The played part of the progress ring. `null` is YouVersion orange.
 * @property progressTrackColor The unplayed part of the progress ring. `null` is a gray that suits a light or dark
 *     theme.
 * @property onPlaybackStarted Called on the main thread each time the card's audio starts or resumes.
 * @property onPlaybackStopped Called on the main thread each time the card's audio that started pauses, finishes, or
 *     stops, as when another card plays.
 */
@Immutable
public class BibleCardAudioOptions(
    public val buttonBackgroundColor: Color? = null,
    public val buttonForegroundColor: Color? = null,
    public val progressColor: Color? = null,
    public val progressTrackColor: Color? = null,
    public val onPlaybackStarted: (() -> Unit)? = null,
    public val onPlaybackStopped: (() -> Unit)? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleCardAudioOptions) return false
        return buttonBackgroundColor == other.buttonBackgroundColor &&
            buttonForegroundColor == other.buttonForegroundColor &&
            progressColor == other.progressColor &&
            progressTrackColor == other.progressTrackColor &&
            onPlaybackStarted == other.onPlaybackStarted &&
            onPlaybackStopped == other.onPlaybackStopped
    }

    override fun hashCode(): Int {
        var result = buttonBackgroundColor.hashCode()
        result = 31 * result + buttonForegroundColor.hashCode()
        result = 31 * result + progressColor.hashCode()
        result = 31 * result + progressTrackColor.hashCode()
        result = 31 * result + onPlaybackStarted.hashCode()
        result = 31 * result + onPlaybackStopped.hashCode()
        return result
    }

    override fun toString(): String =
        "BibleCardAudioOptions(buttonBackgroundColor=$buttonBackgroundColor, " +
            "buttonForegroundColor=$buttonForegroundColor, progressColor=$progressColor, " +
            "progressTrackColor=$progressTrackColor, onPlaybackStarted=$onPlaybackStarted, " +
            "onPlaybackStopped=$onPlaybackStopped)"
}
