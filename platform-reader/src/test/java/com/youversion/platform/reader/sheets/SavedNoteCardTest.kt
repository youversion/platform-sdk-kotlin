package com.youversion.platform.reader.sheets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.PureWhite
import com.youversion.platform.ui.theme.ReaderColorScheme
import com.youversion.platform.ui.theme.ReaderTheme
import com.youversion.platform.ui.theme.TrueBlack
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "xxhdpi")
class SavedNoteCardTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val mark = "\uE000"
    private val backdrop = Color(0xFF3366CC)
    private lateinit var hostView: View
    private lateinit var colorScheme: ColorScheme
    private lateinit var inputModeManager: InputModeManager
    private var readerColorScheme by mutableStateOf(PureWhite)
    private var isEnabled by mutableStateOf(true)
    private var isInteractive by mutableStateOf(true)

    private fun renderIn(
        readerColorScheme: ReaderColorScheme,
        content: @Composable () -> Unit,
    ) {
        this.readerColorScheme = readerColorScheme
        composeTestRule.setContent {
            BibleReaderMaterialTheme(readerColorScheme = this.readerColorScheme) {
                hostView = LocalView.current
                inputModeManager = LocalInputModeManager.current
                colorScheme = MaterialTheme.colorScheme
                Box(modifier = Modifier.fillMaxSize().background(backdrop).padding(40.dp)) { content() }
            }
        }
    }

    private fun renderCardIn(
        readerColorScheme: ReaderColorScheme,
        content: String = "",
    ) {
        val note = Note("n1", null, content, null, null, null, null, NoteStatus.PRIVATE, null, null)
        renderIn(readerColorScheme) {
            SavedNoteCard(
                note = note,
                referenceTitle = "John 3:16",
                isEnabled = isEnabled,
                isInteractive = isInteractive,
                onClick = {},
                onDelete = {},
            )
        }
    }

    private fun renderPillIn(readerColorScheme: ReaderColorScheme) =
        renderIn(readerColorScheme) { NoteVisibilityPill(isPublic = false, modifier = Modifier.testTag("pill")) }

    private fun bounds(tag: String): Rect =
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun pixel(
        x: Float,
        y: Float,
    ): Color {
        val bitmap = Bitmap.createBitmap(hostView.width, hostView.height, Bitmap.Config.ARGB_8888)
        composeTestRule.runOnUiThread { hostView.draw(Canvas(bitmap)) }
        return Color(bitmap.getPixel(x.toInt(), y.toInt()))
    }

    private fun cardColor(): Color = bounds("saved_note_card").let { pixel(it.left + 6f, it.center.y) }

    private fun colorBelowCard(): Color = bounds("saved_note_card").let { pixel(it.center.x, it.bottom + 6f) }

    private fun outlineColor(): Color = bounds("saved_note_card").let { pixel(it.left + 3f, it.center.y) }

    private fun focusCard() {
        composeTestRule.runOnUiThread { inputModeManager.requestInputMode(InputMode.Keyboard) }
        composeTestRule.onNodeWithTag("saved_note_card").requestFocus().assertIsFocused()
    }

    private fun contrast(
        one: Color,
        other: Color,
    ): Float {
        val luminances = listOf(one.luminance(), other.luminance())
        return (luminances.max() + 0.05f) / (luminances.min() + 0.05f)
    }

    private fun assertFocusOutlinesCardIn(readerColorScheme: ReaderColorScheme) {
        renderCardIn(readerColorScheme)
        val unfocusedBounds = bounds("saved_note_card")
        val unfocusedTitleBounds = bounds("saved_note_title")
        val (left, top, right, bottom) = unfocusedBounds
        val unfocusedCornerColor = pixel(left + 1f, top + 1f)
        assertEquals(cardColor(), outlineColor())

        focusCard()

        assertEquals(colorScheme.onBackground, outlineColor())
        assertEquals(colorScheme.onBackground, pixel(right - 3f, unfocusedBounds.center.y))
        assertEquals(colorScheme.onBackground, pixel(unfocusedBounds.center.x, top + 3f))
        assertEquals(colorScheme.onBackground, pixel(unfocusedBounds.center.x, bottom - 3f))
        assertEquals(colorScheme.onBackground, pixel(left + 13f, top + 13f))
        assertEquals(unfocusedCornerColor, pixel(left + 1f, top + 1f))
        assertEquals(unfocusedBounds, bounds("saved_note_card"))
        assertEquals(unfocusedTitleBounds, bounds("saved_note_title"))
    }

    private fun pillBorderColor(): Color = bounds("pill").let { pixel(it.center.x, it.top + 1f) }

    @Test
    fun `a card in a light theme is the background color raised by a shadow`() {
        renderCardIn(PureWhite)

        assertNotEquals(colorScheme.surface, colorScheme.background)
        assertEquals(colorScheme.background, cardColor())
        assertNotEquals(backdrop, colorBelowCard())
    }

    @Test
    fun `a card in a dark theme is the surface color with no shadow`() {
        renderCardIn(TrueBlack)

        assertNotEquals(colorScheme.background, colorScheme.surface)
        assertEquals(colorScheme.surface, cardColor())
        assertEquals(backdrop, colorBelowCard())
    }

    @Test
    fun `a focused card in a light theme is outlined along its shape without changing size`() {
        assertFocusOutlinesCardIn(PureWhite)
    }

    @Test
    fun `a focused card in a dark theme is outlined along its shape without changing size`() {
        assertFocusOutlinesCardIn(TrueBlack)
    }

    @Test
    fun `a focused card's outline stands out from the card and the sheet in every theme`() {
        renderCardIn(PureWhite)
        focusCard()

        ReaderTheme.allThemes.forEach { theme ->
            readerColorScheme = theme.colorScheme
            composeTestRule.waitForIdle()

            val cardContrast = contrast(outlineColor(), cardColor())
            val sheetContrast = contrast(outlineColor(), colorScheme.background)
            assertTrue(cardContrast >= 3f, "theme ${theme.id} card contrast is $cardContrast")
            assertTrue(sheetContrast >= 3f, "theme ${theme.id} sheet contrast is $sheetContrast")
        }
    }

    @Test
    fun `a card pressed or tapped in touch mode has no outline`() {
        renderCardIn(PureWhite)
        assertEquals(InputMode.Touch, inputModeManager.inputMode)

        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { down(center) }
        composeTestRule.waitForIdle()
        assertNotEquals(colorScheme.onBackground, outlineColor())

        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertEquals(cardColor(), outlineColor())
    }

    @Test
    fun `a focused card loses its outline once it cannot be tapped and does not get it back`() {
        renderCardIn(PureWhite)
        focusCard()
        assertEquals(colorScheme.onBackground, outlineColor())

        isEnabled = false
        composeTestRule.waitForIdle()
        assertEquals(cardColor(), outlineColor())

        isEnabled = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("saved_note_card").assertIsNotFocused()
        assertEquals(cardColor(), outlineColor())

        focusCard()
        isInteractive = false
        composeTestRule.waitForIdle()
        assertEquals(cardColor(), outlineColor())
    }

    @Test
    fun `focus on the More button leaves the card without an outline`() {
        renderCardIn(PureWhite, content = List(12) { "Line $it" }.joinToString("\n"))
        focusCard()
        assertEquals(colorScheme.onBackground, outlineColor())

        composeTestRule.onRoot().performKeyInput { pressKey(Key.Tab) }

        composeTestRule.onNode(hasText("More") and hasClickAction()).assertIsFocused()
        assertEquals(cardColor(), outlineColor())
    }

    @Test
    fun `the visibility pill in a light theme has the surface variant's border`() {
        renderPillIn(PureWhite)

        assertNotEquals(colorScheme.outline, colorScheme.surfaceVariant)
        assertEquals(colorScheme.surfaceVariant.compositeOver(backdrop).toArgb(), pillBorderColor().toArgb())
    }

    @Test
    fun `the visibility pill in a dark theme has the outline's border`() {
        renderPillIn(TrueBlack)

        assertNotEquals(colorScheme.surfaceVariant, colorScheme.outline)
        assertEquals(colorScheme.outline.compositeOver(backdrop).toArgb(), pillBorderColor().toArgb())
    }

    private fun AnnotatedString.boldText(): List<String> =
        spanStyles.filter { it.item.fontWeight == FontWeight.Bold }.map { text.substring(it.start, it.end) }

    @Test
    fun `the passage is set in bold where the sentence puts it`() {
        val title = addedNoteTitle("$mark にメモを追加しました", "ヨハネ 3:16")

        assertEquals("ヨハネ 3:16 にメモを追加しました", title.text)
        assertEquals(listOf("ヨハネ 3:16"), title.boldText())
        assertEquals(0, title.spanStyles.single().start)
    }

    @Test
    fun `text elsewhere in the sentence that reads like the passage stays regular`() {
        val title = addedNoteTitle("Note on, added on $mark", "on")

        assertEquals("Note on, added on on", title.text)
        assertEquals(18, title.spanStyles.single().start)
        assertEquals(20, title.spanStyles.single().end)
    }

    @Test
    fun `a sentence without the passage is shown as it is`() {
        val title = addedNoteTitle("You added a note", "John 3:16")

        assertEquals("You added a note", title.text)
        assertEquals(emptyList(), title.spanStyles)
    }
}
