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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * The notes saved on [draft]'s passage under a divider and the Previously Saved heading, while [isShown], or
 * [placeholder] once none are left to show. When [isInteractive], each opens for editing through [onEdit] and swipes,
 * one at a time as [swipedNoteId] and [onSwipe] track, to reveal a Delete button that calls [onDelete]. A note whose
 * id is in [expandedNoteIds] starts expanded unless it fits six lines, and [onExpandedChange] is told when one expands
 * or collapses. A note the draft deleted slides toward the start and fades as the rest close the gap, the last one
 * under its heading, and [placeholder] waits until it has left; a note gone for any other reason leaves at once, and so
 * do all of them when [isShown] turns false.
 */
@Composable
internal fun SavedNotesSection(
    draft: NoteDraft,
    isShown: Boolean,
    noteReferenceTitle: (List<BibleReference>) -> String,
    isEnabled: Boolean,
    isInteractive: Boolean,
    swipedNoteId: String?,
    expandedNoteIds: Set<String>,
    onSwipe: (String) -> Unit,
    onExpandedChange: (noteId: String, isExpanded: Boolean) -> Unit,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
    placeholder: @Composable () -> Unit,
) {
    val rows = remember { SavedNoteRows(if (isShown) draft.savedNotes else emptyList()) }
    val notes = if (isShown) rows.notes(draft.savedNotes, draft::hasForgotten) else emptyList()
    SideEffect { rows.commit(notes) }
    val deleteLabel = stringResource(UiR.string.notes_delete)
    val exitDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1 else -1
    if (notes.isEmpty()) {
        placeholder()
    } else {
        SavedNoteRowsColumn(
            notes = notes,
            draft = draft,
            noteReferenceTitle = noteReferenceTitle,
            isEnabled = isEnabled,
            isInteractive = isInteractive,
            swipedNoteId = swipedNoteId,
            expandedNoteIds = expandedNoteIds,
            deleteLabel = deleteLabel,
            exitDirection = exitDirection,
            onSwipe = onSwipe,
            onExpandedChange = onExpandedChange,
            onEdit = onEdit,
            onDelete = onDelete,
            onLeft = rows::leave,
        )
    }
}

@Composable
private fun SavedNoteRowsColumn(
    notes: List<Note>,
    draft: NoteDraft,
    noteReferenceTitle: (List<BibleReference>) -> String,
    isEnabled: Boolean,
    isInteractive: Boolean,
    swipedNoteId: String?,
    expandedNoteIds: Set<String>,
    deleteLabel: String,
    exitDirection: Int,
    onSwipe: (String) -> Unit,
    onExpandedChange: (noteId: String, isExpanded: Boolean) -> Unit,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
    onLeft: (Note) -> Unit,
) {
    val currentOnLeft by rememberUpdatedState(onLeft)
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
        notes.forEach { note ->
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
                    val hasLeft by rememberUpdatedState(!isListed)
                    DisposableEffect(Unit) { onDispose { if (hasLeft) currentOnLeft(note) } }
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
                                    isInitiallyExpanded = note.id in expandedNoteIds,
                                    onExpandedChange = { onExpandedChange(note.id, it) },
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

/**
 * The saved notes a list showed, so a note no longer listed stays in place until it has left. The notes shown are
 * derived in composition and committed once applied, and only a note that finishes leaving invalidates them.
 */
private class SavedNoteRows(
    initialNotes: List<Note>,
) {
    private var shownNotes = initialNotes
    private var leftNoteIds by mutableStateOf(emptySet<String>())

    /** [listed], with the notes last shown that are no longer listed, [isLeaving] and yet to leave kept in place. */
    fun notes(
        listed: List<Note>,
        isLeaving: (Note) -> Boolean,
    ): List<Note> = notesWithLeaving(shownNotes, listed) { isLeaving(it) && it.id !in leftNoteIds }

    /** Records [notes] as shown, once the composition that showed them is applied. */
    fun commit(notes: List<Note>) {
        shownNotes = notes
    }

    /** Stops showing [note] once it has left. */
    fun leave(note: Note) {
        leftNoteIds = leftNoteIds + note.id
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
