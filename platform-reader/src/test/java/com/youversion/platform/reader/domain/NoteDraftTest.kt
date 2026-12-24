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
    private val otherVerse = BibleReference(111, "JHN", 3, 7)
    private val savedNote =
        Note("n1", null, "Loved the world", null, listOf(verse), null, null, NoteStatus.PRIVATE, null, null)
    private val otherNote =
        Note("n2", null, "Wind", null, listOf(otherVerse), null, null, NoteStatus.PRIVATE, null, null)
    private val draft =
        NoteDraft(listOf(verse), setOf(verse), "John 3:16", "user:a", savedNotes = listOf(savedNote, otherNote))
    private val asking = draft.copy(content = "typed").openingSavedNote(savedNote)

    @Test
    fun `a replace is asked until a refresh no longer lists its note, even with others left`() {
        assertTrue(asking.showsReplaceConfirmation)
        assertTrue(asking.listing(listOf(savedNote)).showsReplaceConfirmation)

        val refreshed = asking.listing(listOf(otherNote))

        assertFalse(refreshed.showsReplaceConfirmation)
        assertNull(refreshed.pendingQuestion)
    }

    @Test
    fun `a replace is no longer asked once its note is forgotten`() {
        assertTrue(asking.forgetting(otherNote).showsReplaceConfirmation)

        assertNull(asking.forgetting(savedNote).pendingQuestion)
    }

    @Test
    fun `a replace is no longer asked once the draft moves to a passage that leaves its note out`() {
        assertTrue(asking.listingSavedNotesOnPassage(listOf(verse), "John 3:16").showsReplaceConfirmation)

        assertNull(asking.listingSavedNotesOnPassage(listOf(otherVerse), "John 3:7").pendingQuestion)
    }

    @Test
    fun `agreeing to replace once the note is no longer listed stops asking and keeps the changes`() {
        val replaced = asking.copy(savedNotes = emptyList()).replacingWithPendingEditNote()

        assertNull(replaced.pendingQuestion)
        assertNull(replaced.editingNote)
        assertEquals("typed", replaced.content)
    }

    @Test
    fun `leaving an edit or opening a note stops asking either question`() {
        val discarding = asking.copy(pendingQuestion = NoteQuestion.Discard(NoteDismissal.BACK))

        assertNull(asking.editing(savedNote).pendingQuestion)
        assertNull(asking.leavingEdit().pendingQuestion)
        assertNull(discarding.editing(savedNote).pendingQuestion)
        assertNull(discarding.leavingEdit().pendingQuestion)
    }

    @Test
    fun `a listed note is deletable from the composer and the list but not while a note is edited`() {
        assertTrue(draft.isDeletable(savedNote))
        assertTrue(draft.copy(isSavedNotesOnly = true).isDeletable(savedNote))

        assertFalse(draft.editing(otherNote).isDeletable(savedNote))
        assertFalse(draft.copy(isSavedNotesOnly = true).editing(otherNote).isDeletable(savedNote))
    }

    @Test
    fun `a note that is no longer listed is not deletable`() {
        assertFalse(draft.copy(savedNotes = listOf(otherNote)).isDeletable(savedNote))
    }
}
