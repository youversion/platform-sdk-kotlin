package com.youversion.platform.reader.domain

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteDraftTest {
    private val verse = BibleReference(111, "JHN", 3, 16)
    private val savedNote =
        Note("n1", null, "Loved the world", null, listOf(verse), null, null, NoteStatus.PRIVATE, null, null)
    private val draft =
        NoteDraft(listOf(verse), setOf(verse), "John 3:16", "user:a", savedNotes = listOf(savedNote))

    @Test
    fun `a replace is asked only for a note that is still listed`() {
        val asking = draft.copy(content = "typed").openingSavedNote(savedNote)
        assertTrue(asking.showsReplaceConfirmation)

        assertFalse(asking.copy(savedNotes = emptyList()).showsReplaceConfirmation)
    }

    @Test
    fun `agreeing to replace once the note is no longer listed stops asking and keeps the changes`() {
        val asking = draft.copy(content = "typed").openingSavedNote(savedNote).copy(savedNotes = emptyList())

        val replaced = asking.replacingWithPendingEditNote()

        assertNull(replaced.pendingEditNoteId)
        assertNull(replaced.editingNote)
        assertEquals("typed", replaced.content)
    }

    @Test
    fun `leaving an edit or opening a note stops asking to replace`() {
        val asking = draft.copy(content = "typed").openingSavedNote(savedNote)

        assertNull(asking.editing(savedNote).pendingEditNoteId)
        assertNull(asking.leavingEdit().pendingEditNoteId)
    }
}
