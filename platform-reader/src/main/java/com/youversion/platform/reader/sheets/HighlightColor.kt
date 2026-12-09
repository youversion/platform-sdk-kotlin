package com.youversion.platform.reader.sheets

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.youversion.platform.ui.R as UiR

/**
 * The highlight colors offered by the verse action sheet color picker.
 *
 * Each entry pairs the Compose [color] used to render the swatch with the
 * [hexColor] string consumed by the highlight write actions and color-presence
 * helpers on `BibleReaderViewModel`, plus the localized [nameResId] announced by
 * accessibility services.
 */
internal enum class HighlightColor(
    val color: Color,
    val hexColor: String,
    @StringRes val nameResId: Int,
) {
    Yellow(Color(0xFFFFEC5B), "ffec5b", UiR.string.highlight_yellow),
    Green(Color(0xFFB4FFC1), "b4ffc1", UiR.string.highlight_green),
    Blue(Color(0xFFBBF4FF), "bbf4ff", UiR.string.highlight_blue),
    Orange(Color(0xFFFFDCA7), "ffdca7", UiR.string.highlight_orange),
    Pink(Color(0xFFFFCFF8), "ffcff8", UiR.string.highlight_pink),
    Purple(Color(0xFFDFDCFF), "dfdcff", UiR.string.highlight_purple),
}

/**
 * One color in a highlight picker, as the Swift SDK's `BibleReaderHighlightColors.Swatch`.
 *
 * @property hexColor The color to add or remove, as saved when [isSelected] so removing it matches what is stored.
 * @property highlightColor The palette entry with the same red, green and blue, or null for a color outside the palette.
 * @property isSelected Whether the color is on the whole selection, so tapping it removes the color.
 */
internal data class HighlightSwatch(
    val hexColor: String,
    val highlightColor: HighlightColor?,
    val isSelected: Boolean,
)
