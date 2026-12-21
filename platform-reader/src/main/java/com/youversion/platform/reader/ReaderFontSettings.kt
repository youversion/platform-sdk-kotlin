package com.youversion.platform.reader

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.youversion.platform.ui.theme.UntitledSerif

/**
 * A utility object that provides constants and helper functions for managing font settings
 * within the reader feature.
 */
internal object ReaderFontSettings {
    val availableSizes = listOf(9.sp, 12.sp, 15.sp, 18.sp, 21.sp, 24.sp)
    val DEFAULT_FONT_SIZE: TextUnit = 18.sp

    /**
     * Extra space between lines as a fraction of the current font size, ordered
     * smallest → largest so [nextLineSpacingFraction] can advance by choosing the next
     * value greater than the current selection.
     */
    val availableLineSpacingFractions: List<Float> = listOf(0.3f, 0.4f, 0.6f)
    const val DEFAULT_LINE_SPACING_FRACTION: Float = 0.4f

    val DEFAULT_FONT_DEFINITION: FontDefinition = FontDefinition("Untitled Serif", UntitledSerif)

    val defaultFontDefinitions: List<FontDefinition> =
        listOf(
            FontDefinition("Untitled Serif", UntitledSerif),
            FontDefinition("Serif", FontFamily.Serif),
            FontDefinition("System Default", FontFamily.Default),
            FontDefinition("Cursive", FontFamily.Cursive),
            FontDefinition("Sans Serif", FontFamily.SansSerif),
            FontDefinition("Monospace", FontFamily.Monospace),
        )

    /**
     * Finds the next available font size smaller than the current one.
     * @param currentSize The current font size as an Int.
     * @return The next smaller size, or first value if the current size is the smallest.
     */
    fun nextSmallerFontSize(currentSize: TextUnit): TextUnit =
        availableSizes.lastOrNull { it < currentSize } ?: availableSizes.first()

    /**
     * Finds the next available font size larger than the current one.
     * @param currentSize The current font size as an Int.
     * @return The next larger size, or last value if the current size is the largest.
     */
    fun nextLargerFontSize(currentSize: TextUnit): TextUnit =
        availableSizes.firstOrNull { it > currentSize } ?: availableSizes.last()

    /**
     * Advances to the next line-spacing fraction, wrapping back to the smallest option
     * when the current selection is already the largest. Mirrors Swift's
     * `ReaderFonts.nextLineSpacing`.
     * @param currentFraction The current extra leading, as a fraction of the font size.
     * @return The smallest option greater than [currentFraction], or the smallest option
     * overall if [currentFraction] is already the largest (wrap).
     */
    fun nextLineSpacingFraction(currentFraction: Float): Float =
        availableLineSpacingFractions.firstOrNull { it > currentFraction }
            ?: availableLineSpacingFractions.first()
}

/** A font the reader offers in its font settings, and sets the Bible text in once the reader picks it. */
public class FontDefinition(
    /** The name the font settings show for this font. */
    public val fontName: String,
    /** The font family the Bible text is set in. */
    public val fontFamily: FontFamily,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FontDefinition) return false
        return fontName == other.fontName &&
            fontFamily == other.fontFamily
    }

    override fun hashCode(): Int {
        var result = fontName.hashCode()
        result = 31 * result + fontFamily.hashCode()
        return result
    }

    override fun toString(): String = "FontDefinition(fontName=$fontName, fontFamily=$fontFamily)"
}
