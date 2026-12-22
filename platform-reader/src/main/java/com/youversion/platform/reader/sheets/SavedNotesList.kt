package com.youversion.platform.reader.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.reader.domain.NoteDraft
import com.youversion.platform.ui.R as UiR

/**
 * The notes saved on [draft]'s passage under a divider and the Previously Saved heading, while [isShown]. When
 * [isInteractive], each opens for editing through [onEdit] and swipes, one at a time as [swipedNoteId] and [onSwipe]
 * track, to reveal a Delete button that calls [onDelete]. A note the draft deleted slides toward the start and fades
 * as the rest close the gap, the last one under its heading; a note gone for any other reason leaves at once.
 */
@Composable
internal fun SavedNotesSection(
    draft: NoteDraft,
    isShown: Boolean,
    noteReferenceTitle: (List<BibleReference>) -> String,
    isEnabled: Boolean,
    isInteractive: Boolean,
    swipedNoteId: String?,
    onSwipe: (String) -> Unit,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
) {
    val rows = remember { SavedNoteRows(draft.savedNotes) }
    rows.show(if (isShown) draft.savedNotes else emptyList(), draft::hasForgotten)
    val deleteLabel = stringResource(UiR.string.notes_delete)
    val exitDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1 else -1
    if (rows.hasNotes) {
        SavedNoteRowsColumn(
            rows = rows,
            draft = draft,
            noteReferenceTitle = noteReferenceTitle,
            isEnabled = isEnabled,
            isInteractive = isInteractive,
            swipedNoteId = swipedNoteId,
            deleteLabel = deleteLabel,
            exitDirection = exitDirection,
            onSwipe = onSwipe,
            onEdit = onEdit,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun SavedNoteRowsColumn(
    rows: SavedNoteRows,
    draft: NoteDraft,
    noteReferenceTitle: (List<BibleReference>) -> String,
    isEnabled: Boolean,
    isInteractive: Boolean,
    swipedNoteId: String?,
    deleteLabel: String,
    exitDirection: Int,
    onSwipe: (String) -> Unit,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
) {
    Column {
        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(UiR.string.notes_previously_saved),
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = NoteSheetInset).semantics { heading() },
        )
        rows.notes.forEach { note ->
            key(note.id) {
                val isListed = draft.isListed(note)
                AnimatedVisibility(
                    visible = isListed,
                    enter = EnterTransition.None,
                    exit =
                        slideOutHorizontally(noteSheetTween()) { width -> exitDirection * width } +
                            fadeOut(noteSheetTween()) +
                            shrinkVertically(noteSheetTween(), shrinkTowards = Alignment.Top, clip = false),
                ) {
                    DisposableEffect(Unit) { onDispose { rows.remove(note) } }
                    Box(modifier = Modifier.padding(top = 16.dp)) {
                        val card =
                            @Composable {
                                SavedNoteCard(
                                    note = note,
                                    referenceTitle = noteReferenceTitle(note.references.orEmpty()),
                                    isEnabled = isEnabled && isListed,
                                    isInteractive = isInteractive,
                                    onClick = { onEdit(note) },
                                    onDelete = { onDelete(note) },
                                    modifier = Modifier.padding(horizontal = NoteSheetInset),
                                )
                            }
                        if (isInteractive) {
                            SwipeToDeleteRow(
                                label = deleteLabel,
                                isEnabled = isEnabled && isListed,
                                isKeptOpen = swipedNoteId == note.id || !isListed,
                                onSwipeStart = { onSwipe(note.id) },
                                onDelete = { onDelete(note) },
                            ) {
                                card()
                            }
                        } else {
                            card()
                        }
                    }
                }
            }
        }
    }
}

/** The saved notes a list shows: the listed ones, and the ones on their way out until they finish leaving. */
@Stable
private class SavedNoteRows(
    initialNotes: List<Note>,
) {
    var notes by mutableStateOf(initialNotes)
        private set

    /** Whether any note is shown, listed or on its way out. */
    val hasNotes: Boolean
        get() = notes.isNotEmpty()

    /** Shows [listed], keeping notes no longer listed that [isLeaving] in place so they can animate away. */
    fun show(
        listed: List<Note>,
        isLeaving: (Note) -> Boolean,
    ) {
        val shown = notesWithLeaving(notes, listed, isLeaving)
        if (shown != notes) notes = shown
    }

    /** Stops showing [note] once it has left. */
    fun remove(note: Note) {
        notes = notes.filterNot { it.id == note.id }
    }
}

/**
 * [listed], with each note of [shown] that is no longer listed and [isLeaving] kept at its place in [shown], or at the
 * end when the list has since shrunk past it.
 */
internal fun notesWithLeaving(
    shown: List<Note>,
    listed: List<Note>,
    isLeaving: (Note) -> Boolean,
): List<Note> {
    val listedIds = listed.mapTo(HashSet()) { it.id }
    val notes = listed.toMutableList()
    shown.forEachIndexed { index, note ->
        if (note.id !in listedIds && isLeaving(note)) notes.add(minOf(index, notes.size), note)
    }
    return notes
}
