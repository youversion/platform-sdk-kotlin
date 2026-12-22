package com.youversion.platform.reader.sheets

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import org.junit.Test
import kotlin.test.assertEquals

class SavedNoteCardTest {
    private val mark = "\uE000"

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
