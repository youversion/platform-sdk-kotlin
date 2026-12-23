package com.youversion.platform.reader.domain

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.highlights.models.highlightRgbOrNull
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteCreateRequest
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.core.notes.models.NoteUpdate
import java.util.UUID

/**
 * A note the reader is composing for a verse selection, owned by the reader rather than the server until it saves.
 *
 * It belongs to the session in [sessionId], so it is dropped rather than saved when another account signs in. A
 * draft captured while signed out has no session yet and takes the one that signs in to continue it.
 *
 * [requestId] identifies the create to the server, so retrying a failed save does not create the note twice. It
 * changes with the text, visibility, or color, since that is a different note.
 *
 * @property references The selected verses, sorted and merged into ranges with gaps kept.
 * @property selection The verses as the reader selected them, restored when composing is abandoned before it opens.
 * @property referenceTitle The passage shown at the top of the composer and over the list of saved notes.
 * @property sessionId The session the draft belongs to, or `null` while signed out.
 * @property savedNotes The notes already attached to the passage, newest first, listed below the composer and on the
 *     list-only sheet, kept in step with the notes the reader has loaded for it.
 * @property isSavedNotesOnly Whether the sheet opened as the list of [savedNotes] with no composer, as it does from a
 *     tapped note marker. Editing a note from the list returns to the list.
 * @property hasSavedNotesLoadFailed Whether the refresh that was to fill the emptied list of [savedNotes] failed.
 * @property forgottenNoteIds The ids of saved notes this draft learned are gone from the server, kept out of
 *     [savedNotes] even while the loaded notes still list them.
 * @property editingNote The saved note the sheet is editing, or `null` while composing a new one. Its text,
 *     visibility, and color are what [hasChanges] compares against.
 * @property editingCount How many times this draft opened a saved note for editing. With [view] it makes [viewKey].
 * @property content The note's text; empty saves the passage alone.
 * @property isPublic Whether anyone can see the note rather than only its author.
 * @property hexColor The note's color as six lowercase hexadecimal digits, or `null` for none.
 * @property requestId The create's request id.
 * @property isSaving Whether a save is in flight.
 * @property isDeleting Whether a saved note's deletion is in flight.
 * @property showsSaveError Whether the last save or deletion failed and the reader has yet to acknowledge it.
 * @property pendingQuestion The question the reader is asked before unsaved changes are lost, or `null` while none is.
 *     Only one is asked at a time: when a card tap and a way out of the sheet both arrive before the sheet redraws, the
 *     later one's question replaces the earlier one's. It goes once it no longer applies, when no unsaved changes are
 *     left or its note is no longer listed, and when the reader opens a note, leaves an edit, or starts a save or
 *     deletion, even one held while the reader signs in or refused for want of the notes permission.
 */
internal data class NoteDraft(
    val references: List<BibleReference>,
    val selection: Set<BibleReference>,
    val referenceTitle: String,
    val sessionId: String?,
    val savedNotes: List<Note> = emptyList(),
    val isSavedNotesOnly: Boolean = false,
    val hasSavedNotesLoadFailed: Boolean = false,
    val forgottenNoteIds: Set<String> = emptySet(),
    val editingNote: Note? = null,
    val editingCount: Int = 0,
    val content: String = "",
    val isPublic: Boolean = false,
    val hexColor: String? = null,
    val requestId: String = UUID.randomUUID().toString(),
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val showsSaveError: Boolean = false,
    val pendingQuestion: NoteQuestion? = null,
) {
    /** What the sheet shows: [NoteView.EDIT] while a saved note is edited, otherwise the list or the composer. */
    val view: NoteView
        get() =
            when {
                editingNote != null -> NoteView.EDIT
                isSavedNotesOnly -> NoteView.SAVED_NOTES
                else -> NoteView.COMPOSER
            }

    /**
     * The view the sheet shows, told apart from an earlier view of the same kind: each opening of a saved note, and the
     * view the reader leaves it for, has its own. The sheet shows each afresh rather than in a view that is still
     * leaving, which would bring back the text that view held, and names it with each field change, so a change made
     * in a view that is no longer open is not applied to the one that is.
     */
    val viewKey: NoteViewKey
        get() = NoteViewKey(view, editingCount)

    /** Whether the reader is being asked to discard unsaved changes. */
    val showsDiscardConfirmation: Boolean
        get() = pendingQuestion is NoteQuestion.Discard

    /** Whether the reader is being asked to replace unsaved changes with the saved note [pendingQuestion] names. */
    val showsReplaceConfirmation: Boolean
        get() = pendingQuestion is NoteQuestion.Replace

    /** Whether the edited note can be deleted: it is still among [savedNotes]. */
    val isEditingNoteDeletable: Boolean
        get() = editingNote?.let(::isListed) == true

    /**
     * Whether deleting the note this view offers, the edited note while editing and a listed note otherwise, keeps
     * text the reader typed for a new note, as [deleting] does.
     */
    val isTextKeptOnDelete: Boolean
        get() = content.isNotEmpty() && hasTextChanges

    /**
     * Whether the view shows the saved notes, even once none are left: always in the list, and in the composer only
     * until the reader types.
     */
    val showsSavedNotes: Boolean
        get() =
            when (view) {
                NoteView.COMPOSER -> content.isEmpty()
                NoteView.SAVED_NOTES -> true
                NoteView.EDIT -> false
            }

    /** The edited note's passage, or `null` when no note is edited or its passage cannot be read. */
    val editingReferences: List<BibleReference>?
        get() = editingNote?.references?.takeIf { it.isNotEmpty() }

    /** Whether the list of saved notes is shown with none in it. */
    val isSavedNotesListEmpty: Boolean
        get() = view == NoteView.SAVED_NOTES && savedNotes.isEmpty()

    /** Whether the list of saved notes is shown empty, waiting for the notes to refresh. */
    val showsSavedNotesProgress: Boolean
        get() = isSavedNotesListEmpty && !hasSavedNotesLoadFailed

    /** Whether the list of saved notes is shown empty because the notes could not be refreshed. */
    val showsSavedNotesError: Boolean
        get() = isSavedNotesListEmpty && hasSavedNotesLoadFailed

    /** Whether a save or deletion is in flight. */
    val isBusy: Boolean
        get() = isSaving || isDeleting

    /** Whether the text differs from [editingNote]'s, or from empty for a new note. */
    val hasTextChanges: Boolean
        get() = content != editingNote?.content.orEmpty()

    /** Whether the visibility differs from [editingNote]'s, or from private for a new note. */
    val hasVisibilityChanges: Boolean
        get() = isPublic != (editingNote?.status == NoteStatus.PUBLIC)

    /** Whether the color differs from [editingNote]'s, or from none for a new note. */
    val hasColorChanges: Boolean
        get() = hexColor != editingNote?.color

    /** Whether the text, visibility, or color differs from [editingNote], or from a new, empty note. */
    val hasChanges: Boolean
        get() = hasTextChanges || hasVisibilityChanges || hasColorChanges

    /**
     * Whether Save can run: always for a new note in the composer, which may save the passage alone, never for the
     * list of saved notes, and for a saved note only once a field changed, without emptying text the server requires.
     */
    val isSaveAllowed: Boolean
        get() =
            !isBusy &&
                when (view) {
                    NoteView.COMPOSER -> true
                    NoteView.SAVED_NOTES -> false
                    NoteView.EDIT -> hasChanges && (content.isNotEmpty() || !hasTextChanges)
                }

    private val status: NoteStatus
        get() = if (isPublic) NoteStatus.PUBLIC else NoteStatus.PRIVATE

    /** Whether the note's color is [hexColor], however either is spelled. */
    fun hasColor(hexColor: String): Boolean = this.hexColor?.let(::highlightRgbOrNull) == highlightRgbOrNull(hexColor)

    /**
     * This draft with the given note fields, under a new [requestId] when any of them changed. A color that matches
     * [editingNote]'s keeps its saved spelling, so choosing it again is not a change. The list of saved notes has no
     * fields, so it stays as it is. A question over unsaved changes goes once none are left.
     */
    fun edited(
        content: String = this.content,
        isPublic: Boolean = this.isPublic,
        hexColor: String? = this.hexColor,
    ): NoteDraft {
        val savedHexColor = editingNote?.color
        val color =
            if (hexColor != null && savedHexColor != null &&
                highlightRgbOrNull(hexColor) == highlightRgbOrNull(savedHexColor)
            ) {
                savedHexColor
            } else {
                hexColor
            }
        if (view == NoteView.SAVED_NOTES ||
            (content == this.content && isPublic == this.isPublic && color == this.hexColor)
        ) {
            return this
        }
        return copy(
            content = content,
            isPublic = isPublic,
            hexColor = color,
            requestId = UUID.randomUUID().toString(),
        ).askingOnlyWhatApplies()
    }

    /** The request that creates this draft as a new note on [references]. */
    fun createRequest(): NoteCreateRequest =
        NoteCreateRequest(
            content = content,
            status = status,
            requestId = requestId,
            color = hexColor,
            references = references,
        )

    /**
     * The update that changes [editingNote] to this draft, naming only the fields that changed. Removing the color
     * clears it explicitly; the passage and every other field stay as saved.
     */
    fun update(): NoteUpdate =
        NoteUpdate(
            content = content.takeIf { hasTextChanges },
            color =
                when {
                    !hasColorChanges -> null
                    hexColor == null -> NoteUpdate.Field.Clear
                    else -> NoteUpdate.Field.Value(hexColor)
                },
            status = status.takeIf { hasVisibilityChanges },
        )

    /**
     * This draft back where [editingNote] was opened from: an empty new note on [references] in the composer, or the
     * list of [savedNotes] when [isSavedNotesOnly].
     */
    fun leavingEdit(): NoteDraft =
        copy(
            editingNote = null,
            content = "",
            isPublic = false,
            hexColor = null,
            requestId = UUID.randomUUID().toString(),
            pendingQuestion = null,
        )

    /**
     * This draft editing [note], with its text, visibility, and color loaded and any unsaved changes replaced, counted
     * in [editingCount] as a new opening.
     */
    fun editing(note: Note): NoteDraft =
        copy(
            editingNote = note,
            editingCount = editingCount + 1,
            content = note.content,
            isPublic = note.status == NoteStatus.PUBLIC,
            hexColor = note.color,
            pendingQuestion = null,
        )

    /**
     * This draft once the reader opens the saved note with [note]'s id: editing the listed note, or, over unsaved
     * changes, asking first to replace them with it in place of any question already asked. Nothing changes when no
     * listed note has that id.
     */
    fun openingSavedNote(note: Note): NoteDraft {
        val listed = savedNotes.find { it.id == note.id } ?: return this
        return if (hasChanges) copy(pendingQuestion = NoteQuestion.Replace(listed.id)) else editing(listed)
    }

    /**
     * This draft once the reader agrees to replace unsaved changes: editing the listed note the replace question
     * names, or no longer asking when that note is no longer listed. Nothing changes while no replace is asked.
     */
    fun replacingWithPendingEditNote(): NoteDraft {
        val question = pendingQuestion as? NoteQuestion.Replace ?: return this
        return savedNotes.find { it.id == question.noteId }?.let(::editing) ?: copy(pendingQuestion = null)
    }

    /** This draft no longer asking to replace unsaved changes. Nothing changes while it asks to discard them. */
    fun cancellingReplace(): NoteDraft = if (showsReplaceConfirmation) copy(pendingQuestion = null) else this

    /** This draft no longer asking to discard unsaved changes. Nothing changes while it asks to replace them. */
    fun cancellingDiscard(): NoteDraft = if (showsDiscardConfirmation) copy(pendingQuestion = null) else this

    /**
     * This draft without a [pendingQuestion] that no longer applies: one asked over unsaved changes that are gone, or
     * one to replace them with a note that is no longer listed.
     */
    private fun askingOnlyWhatApplies(): NoteDraft {
        val question = pendingQuestion
        val isApplicable =
            hasChanges && (question !is NoteQuestion.Replace || savedNotes.any { it.id == question.noteId })
        return if (isApplicable) this else copy(pendingQuestion = null)
    }

    /**
     * This draft once the reader deletes [note]: as [forgetting] it, but when it was being edited, only the fields the
     * reader changed are kept for the new note and the rest are emptied, so the deleted note is not saved again. The
     * new note is on the deleted note's passage, titled by [referenceTitleFor]. With nothing kept, it returns to where
     * the note was opened from, as [leavingEdit] does.
     */
    fun deleting(
        note: Note,
        referenceTitleFor: (List<BibleReference>) -> String,
    ): NoteDraft {
        val remaining = forgetting(note)
        if (editingNote?.id != note.id) return remaining
        val kept =
            remaining.copy(
                content = if (hasTextChanges) content else "",
                isPublic = hasVisibilityChanges && isPublic,
                hexColor = if (hasColorChanges) hexColor else null,
            )
        if (!kept.hasChanges) return kept.copy(isSavedNotesOnly = isSavedNotesOnly)
        val passage = note.references.orEmpty()
        return kept.listingSavedNotesOnPassage(passage, referenceTitleFor(passage))
    }

    /**
     * This draft listing [notes], leaving out the ones it learned are gone from the server. Once there are any to list,
     * an earlier failed refresh no longer counts. The reader is no longer asked to replace unsaved changes with a note
     * that is not listed, whether or not any are left.
     */
    fun listing(notes: List<Note>): NoteDraft {
        val listed = notes.filterNot { it.id in forgottenNoteIds }
        return copy(
            savedNotes = listed,
            hasSavedNotesLoadFailed = hasSavedNotesLoadFailed && listed.isEmpty(),
        ).askingOnlyWhatApplies()
    }

    /**
     * This draft on [passage] with [referenceTitle], listing only the saved notes attached to that passage, and no
     * longer asking to replace unsaved changes with a note that is left out.
     */
    fun listingSavedNotesOnPassage(
        passage: List<BibleReference>,
        referenceTitle: String,
    ): NoteDraft =
        copy(
            references = passage,
            referenceTitle = referenceTitle,
            savedNotes =
                savedNotes.filter { saved ->
                    saved.references.orEmpty().any { attached -> passage.any(attached::overlaps) }
                },
        ).askingOnlyWhatApplies()

    /** Whether [note] is still among [savedNotes], so it can be deleted. */
    fun isListed(note: Note): Boolean = savedNotes.any { it.id == note.id }

    /** Whether this draft learned [note] is gone from the server, as it does once the reader deletes it. */
    fun hasForgotten(note: Note): Boolean = note.id in forgottenNoteIds

    /**
     * This draft once [note] is gone from the server: gone from [savedNotes], no longer named by a question to replace
     * unsaved changes with it, and no longer edited. When it was being edited, every field is kept for a new note in
     * the composer, even one opened from the list alone, under a new [requestId] so an earlier create that may have
     * reached the server is not reused.
     */
    fun forgetting(note: Note): NoteDraft {
        val remaining =
            copy(
                savedNotes = savedNotes.filterNot { it.id == note.id },
                forgottenNoteIds = forgottenNoteIds + note.id,
            ).askingOnlyWhatApplies()
        if (editingNote?.id != note.id) return remaining
        return remaining.copy(
            editingNote = null,
            isSavedNotesOnly = false,
            requestId = UUID.randomUUID().toString(),
        )
    }
}

/** What the notes sheet shows for a [NoteDraft]. */
internal enum class NoteView {
    /** A new note's fields, with the saved notes on its passage listed below until the reader types. */
    COMPOSER,

    /** Only the saved notes on the passage, as a tapped note marker opens them. */
    SAVED_NOTES,

    /** A saved note's fields, with Back, Close, Delete and Save. */
    EDIT,
}

/** One opening of a [NoteView], as [NoteDraft.viewKey] names it. */
internal data class NoteViewKey(
    val view: NoteView,
    val editingCount: Int,
)

/** A question the notes sheet asks before unsaved changes are lost, as [NoteDraft.pendingQuestion] holds it. */
internal sealed interface NoteQuestion {
    /** Whether to discard unsaved changes to leave the sheet the way [dismissal] names. */
    data class Discard(
        val dismissal: NoteDismissal,
    ) : NoteQuestion

    /** Whether to replace unsaved changes with the saved note whose id is [noteId]. */
    data class Replace(
        val noteId: String,
    ) : NoteQuestion
}

/** A way out of the notes sheet the reader asked for. */
internal enum class NoteDismissal {
    /** Back from editing a saved note to where it was opened from. */
    BACK,

    /** Close the sheet. */
    CLOSE,
}
