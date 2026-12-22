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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.PureWhite
import com.youversion.platform.ui.theme.ReaderColorScheme
import com.youversion.platform.ui.theme.TrueBlack
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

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

    private fun renderIn(
        readerColorScheme: ReaderColorScheme,
        content: @Composable () -> Unit,
    ) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme(readerColorScheme = readerColorScheme) {
                hostView = LocalView.current
                colorScheme = MaterialTheme.colorScheme
                Box(modifier = Modifier.fillMaxSize().background(backdrop).padding(40.dp)) { content() }
            }
        }
    }

    private fun renderCardIn(readerColorScheme: ReaderColorScheme) {
        val note = Note("n1", null, "", null, null, null, null, NoteStatus.PRIVATE, null, null)
        renderIn(readerColorScheme) {
            SavedNoteCard(
                note = note,
                referenceTitle = "John 3:16",
                isEnabled = true,
                isInteractive = true,
                onClick = {},
                onDelete = {},
            )
        }
    }

    private fun renderPillIn(readerColorScheme: ReaderColorScheme) =
        renderIn(readerColorScheme) { NoteVisibilityPill(isPublic = false, modifier = Modifier.testTag("pill")) }

    private fun bounds(tag: String): Rect = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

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
