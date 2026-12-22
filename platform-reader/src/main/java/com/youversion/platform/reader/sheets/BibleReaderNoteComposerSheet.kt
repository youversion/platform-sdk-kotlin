package com.youversion.platform.reader.sheets

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.highlights.models.highlightRgbOrNull
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.reader.domain.NoteDraft
import com.youversion.platform.reader.domain.NoteView
import com.youversion.platform.reader.icons.BookmarkIcon
import com.youversion.platform.ui.theme.readerColorScheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt
import com.youversion.platform.ui.R as UiR

private const val SAVED_NOTE_COLLAPSED_MAX_LINES = 6

private val noteTimeRegex =
    Regex("""(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:?\d{2})?""")

/**
 * The notes sheet for [draft], showing one of three views in place as [NoteDraft.view] changes, with a fade.
 *
 * The composer shows the passage, a Private/Public control, a text field, the highlight colors in palette order, and
 * Cancel and Save. The list of saved notes shows the passage and Close. Both list the notes already saved on the
 * passage, each titled with the passage [noteReferenceTitle] gives for its attachment; while it is empty, the list
 * alone shows a progress indicator, or an error once the notes could not be refreshed. Tapping a saved note calls
 * [onEditSavedNote] to edit it, after the reader confirms replacing any unsaved changes. Swiping a saved note toward
 * the start, or its accessibility action, calls [onDeleteSavedNote] once the reader confirms. Without
 * [hasSavedNoteActions], saved notes can only be read.
 *
 * The edit view shows Back, Close, the note's passage and Private/Public control, its text, the highlight colors, and
 * Delete and Save. Back and system Back call [onBack]; Delete, offered while the note is still listed, asks before it
 * calls [onDeleteSavedNote]. Save waits for a change. The delete confirmation says whether typed text is kept.
 *
 * Swiping the sheet away, system Back outside the edit view, Close, and Cancel call [onDismissRequest] rather than
 * closing it, so the reader is asked before unsaved changes are lost; the sheet closes once the draft is gone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BibleReaderNoteComposerSheet(
    draft: NoteDraft,
    hasSavedNoteActions: Boolean,
    noteReferenceTitle: (List<BibleReference>) -> String,
    onUpdate: (content: String, isPublic: Boolean, hexColor: String?) -> Unit,
    onSave: () -> Unit,
    onEditSavedNote: (Note) -> Unit,
    onDeleteSavedNote: (Note) -> Unit,
    onBack: () -> Unit,
    onDismissRequest: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onCancelDiscard: () -> Unit,
    onDismissSaveError: () -> Unit,
) {
    val currentDraft by rememberUpdatedState(draft)
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { value ->
                if (value == SheetValue.Hidden && (currentDraft.hasChanges || currentDraft.isBusy)) {
                    currentOnDismissRequest()
                    false
                } else {
                    true
                }
            },
        )
    var noteToEdit by remember { mutableStateOf<Note?>(null) }
    var noteToDelete by remember { mutableStateOf<Note?>(null) }
    LaunchedEffect(noteToDelete, draft.savedNotes) {
        if (noteToDelete?.let(draft::isListed) == false) noteToDelete = null
    }
    LaunchedEffect(draft.showsDiscardConfirmation) {
        if (!draft.showsDiscardConfirmation && !sheetState.isVisible) {
            sheetState.show()
        }
    }

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismissRequest,
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.testTag("note_composer_sheet"),
    ) {
        BackHandler(enabled = draft.view == NoteView.EDIT, onBack = onBack)
        AnimatedContent(
            targetState = draft,
            contentKey = { it.view },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "note_sheet_view",
        ) { shown ->
            val isEnabled = transition.targetState == EnterExitState.Visible && !shown.isBusy
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (shown.view) {
                    NoteView.COMPOSER -> {
                        NoteComposer(
                            draft = shown,
                            isEnabled = isEnabled,
                            onUpdate = onUpdate,
                            onSave = onSave,
                            onCancel = onDismissRequest,
                        )
                    }

                    NoteView.SAVED_NOTES -> {
                        SavedNotesHeader(
                            referenceTitle = shown.referenceTitle,
                            isEnabled = isEnabled,
                            onClose = onDismissRequest,
                        )
                    }

                    NoteView.EDIT -> {
                        NoteEditor(
                            draft = shown,
                            referenceTitle = shown.editingReferences?.let(noteReferenceTitle) ?: shown.referenceTitle,
                            isEnabled = isEnabled,
                            onUpdate = onUpdate,
                            onSave = onSave,
                            onBack = onBack,
                            onClose = onDismissRequest,
                            onDelete = { noteToDelete = shown.editingNote },
                        )
                    }
                }
                if (shown.showsSavedNotesProgress) {
                    val loadingLabel = stringResource(UiR.string.loading)
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier =
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .semantics { contentDescription = loadingLabel }
                                .testTag("saved_notes_progress"),
                    )
                }
                if (shown.showsSavedNotesError) {
                    Text(
                        text = stringResource(UiR.string.generic_request_error_body),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
                if (shown.showsSavedNotes) {
                    if (shown.view == NoteView.COMPOSER) {
                        Text(
                            text = stringResource(UiR.string.notes_previously_saved),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    shown.savedNotes.forEach { note ->
                        key(note.id) {
                            SavedNoteCard(
                                note = note,
                                referenceTitle = noteReferenceTitle(note.references.orEmpty()),
                                isEnabled = isEnabled,
                                isInteractive = hasSavedNoteActions,
                                onClick = {
                                    if (shown.hasChanges) noteToEdit = note else onEditSavedNote(note)
                                },
                                onDelete = { noteToDelete = note },
                            )
                        }
                    }
                }
            }
        }
    }

    noteToEdit?.let { note ->
        ConfirmationDialog(
            title = stringResource(UiR.string.notes_replace_title),
            message = stringResource(UiR.string.notes_replace_message),
            confirmLabel = stringResource(UiR.string.notes_replace),
            onConfirm = {
                noteToEdit = null
                onEditSavedNote(note)
            },
            onCancel = { noteToEdit = null },
        )
    }

    noteToDelete?.takeIf(draft::isListed)?.let { note ->
        ConfirmationDialog(
            title = stringResource(UiR.string.notes_delete_title),
            message =
                stringResource(
                    if (draft.isTextKeptOnDelete) {
                        UiR.string.notes_delete_message
                    } else {
                        UiR.string.notes_delete_permanent_message
                    },
                ),
            confirmLabel = stringResource(UiR.string.notes_delete),
            onConfirm = {
                noteToDelete = null
                onDeleteSavedNote(note)
            },
            onCancel = { noteToDelete = null },
        )
    }

    if (draft.showsDiscardConfirmation) {
        ConfirmationDialog(
            title = stringResource(UiR.string.notes_discard_title),
            message = stringResource(UiR.string.notes_discard_message),
            confirmLabel = stringResource(UiR.string.notes_discard),
            onConfirm = onConfirmDiscard,
            onCancel = onCancelDiscard,
        )
    }

    if (draft.showsSaveError) {
        AlertDialog(
            onDismissRequest = onDismissSaveError,
            title = { Text(stringResource(UiR.string.error)) },
            text = { Text(stringResource(UiR.string.generic_request_error_body)) },
            confirmButton = {
                TextButton(onClick = onDismissSaveError) { Text(stringResource(UiR.string.ok)) }
            },
        )
    }
}

/** A new note's passage and visibility, its text, the highlight colors, and Cancel and Save. */
@Composable
private fun NoteComposer(
    draft: NoteDraft,
    isEnabled: Boolean,
    onUpdate: (content: String, isPublic: Boolean, hexColor: String?) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NoteHeader(
            referenceTitle = draft.referenceTitle,
            isPublic = draft.isPublic,
            isEnabled = isEnabled,
            onToggleVisibility = { onUpdate(draft.content, !draft.isPublic, draft.hexColor) },
        )
        NoteTextField(
            content = draft.content,
            isEnabled = isEnabled,
            maxLines = 3,
            onContentChange = { onUpdate(it, draft.isPublic, draft.hexColor) },
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).alpha(if (isEnabled) 1f else 0.5f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NoteColorSwatches(draft = draft, isEnabled = isEnabled, onUpdate = onUpdate)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onCancel,
                enabled = isEnabled,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        disabledContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
            ) {
                Text(stringResource(UiR.string.cancel))
            }
            Spacer(modifier = Modifier.weight(1f))
            NoteSaveButton(draft = draft, isEnabled = isEnabled, onSave = onSave)
        }
    }
}

/**
 * A saved note being edited: Back, the Edit title and Close, then a card with its passage, visibility, text and
 * highlight colors, then Delete, while [NoteDraft.isEditingNoteDeletable], and Save.
 */
@Composable
private fun NoteEditor(
    draft: NoteDraft,
    referenceTitle: String,
    isEnabled: Boolean,
    onUpdate: (content: String, isPublic: Boolean, hexColor: String?) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onDelete: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(draft.editingNote?.id) { focusRequester.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, enabled = isEnabled, modifier = Modifier.testTag("note_back_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(UiR.string.back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(UiR.string.notes_edit),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            NoteCloseButton(isEnabled = isEnabled, onClose = onClose)
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = referenceTitle,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                NoteVisibilityToggle(
                    isPublic = draft.isPublic,
                    isEnabled = isEnabled,
                    onToggle = { onUpdate(draft.content, !draft.isPublic, draft.hexColor) },
                )
            }
            NoteTextField(
                content = draft.content,
                isEnabled = isEnabled,
                maxLines = 6,
                onContentChange = { onUpdate(it, draft.isPublic, draft.hexColor) },
                modifier = Modifier.focusRequester(focusRequester),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.alpha(if (isEnabled) 1f else 0.5f),
            ) {
                NoteColorSwatches(draft = draft, isEnabled = isEnabled, onUpdate = onUpdate)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (draft.isEditingNoteDeletable) {
                TextButton(
                    onClick = onDelete,
                    enabled = isEnabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("note_delete_button"),
                ) {
                    Text(stringResource(UiR.string.notes_delete))
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            NoteSaveButton(draft = draft, isEnabled = isEnabled, onSave = onSave)
        }
    }
}

/** The list of saved notes' header: the passage they are on, and Close. */
@Composable
private fun SavedNotesHeader(
    referenceTitle: String,
    isEnabled: Boolean,
    onClose: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = referenceTitle,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        NoteCloseButton(isEnabled = isEnabled, onClose = onClose)
    }
}

@Composable
private fun NoteCloseButton(
    isEnabled: Boolean,
    onClose: () -> Unit,
) {
    IconButton(onClick = onClose, enabled = isEnabled, modifier = Modifier.testTag("note_close_button")) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = stringResource(UiR.string.close),
            tint = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun NoteSaveButton(
    draft: NoteDraft,
    isEnabled: Boolean,
    onSave: () -> Unit,
) {
    Button(
        onClick = onSave,
        enabled = isEnabled && draft.isSaveAllowed,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onBackground,
                contentColor = MaterialTheme.colorScheme.background,
                disabledContainerColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                disabledContentColor = MaterialTheme.colorScheme.background,
            ),
        modifier = Modifier.testTag("note_save_button"),
    ) {
        if (draft.isSaving) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.background,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(stringResource(UiR.string.notes_save), fontWeight = FontWeight.Bold)
    }
}

/** The highlight colors in palette order, each choosing that color for [draft], or clearing it when chosen. */
@Composable
private fun NoteColorSwatches(
    draft: NoteDraft,
    isEnabled: Boolean,
    onUpdate: (content: String, isPublic: Boolean, hexColor: String?) -> Unit,
) {
    HighlightColor.entries.forEach { highlightColor ->
        val isSelected = draft.hasColor(highlightColor.hexColor)
        HighlightColorButton(
            swatch = HighlightSwatch(highlightColor.hexColor, highlightColor, isSelected),
            contentDescription = stringResource(highlightColor.nameResId),
            onClick = {
                if (isEnabled) {
                    onUpdate(draft.content, draft.isPublic, highlightColor.hexColor.takeUnless { isSelected })
                }
            },
        )
    }
}

/** An alert asking the reader to confirm a destructive [confirmLabel] action, or cancel it. */
@Composable
private fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(UiR.string.cancel)) }
        },
    )
}

@Composable
private fun NoteHeader(
    referenceTitle: String,
    isPublic: Boolean,
    isEnabled: Boolean,
    onToggleVisibility: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = BookmarkIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(UiR.string.notes_save),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = referenceTitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        NoteVisibilityToggle(isPublic = isPublic, isEnabled = isEnabled, onToggle = onToggleVisibility)
    }
}

/** The Private/Public switch, with a touch target at least 48dp tall. */
@Composable
private fun NoteVisibilityToggle(
    isPublic: Boolean,
    isEnabled: Boolean,
    onToggle: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier =
            Modifier
                .heightIn(min = 48.dp)
                .alpha(if (isEnabled) 1f else 0.5f)
                .toggleable(
                    value = isPublic,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = isEnabled,
                    role = Role.Switch,
                    onValueChange = { onToggle() },
                ).testTag("note_visibility_toggle"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier =
                Modifier
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .indication(interactionSource, ripple())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = if (isPublic) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(if (isPublic) UiR.string.notes_public else UiR.string.notes_private),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun NoteTextField(
    content: String,
    isEnabled: Boolean,
    maxLines: Int,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground)
    val label = stringResource(UiR.string.notes_placeholder)
    BasicTextField(
        value = content,
        onValueChange = onContentChange,
        enabled = isEnabled,
        textStyle = textStyle,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
        maxLines = maxLines,
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { contentDescription = label }
                .testTag("note_content_field"),
        decorationBox = { innerTextField ->
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        .padding(12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (content.isEmpty()) {
                    Text(
                        text = label,
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    )
                }
                innerTextField()
            }
        },
    )
}

/**
 * A saved note that opens for editing when tapped, and asks to be deleted when swiped toward the start or through its
 * accessibility action. The swipe springs back, since the note stays until the deletion succeeds. When it is not
 * [isInteractive], it can only be read. [isEnabled] is false while the sheet is busy or changing views.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedNoteCard(
    note: Note,
    referenceTitle: String,
    isEnabled: Boolean,
    isInteractive: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val isPublic = note.status == NoteStatus.PUBLIC
    val shape = RoundedCornerShape(12.dp)
    val deleteLabel = stringResource(UiR.string.notes_delete)
    val swipeState = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = swipeState,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = isInteractive && isEnabled,
        onDismiss = {
            onDelete()
            scope.launch { swipeState.reset() }
        },
        backgroundContent = {
            if (swipeState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 20.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(text = deleteLabel, fontSize = 14.sp, color = MaterialTheme.colorScheme.onError)
                }
            }
        },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("saved_note_card")
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f), shape)
                    .then(
                        if (isInteractive) {
                            Modifier.clickable(enabled = isEnabled, role = Role.Button, onClick = onClick)
                        } else {
                            Modifier
                        },
                    ).semantics(mergeDescendants = true) {
                        if (isInteractive && isEnabled) {
                            customActions =
                                listOf(
                                    CustomAccessibilityAction(deleteLabel) {
                                        onDelete()
                                        true
                                    },
                                )
                        }
                    }.padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(UiR.string.notes_added_note_on, referenceTitle),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (isPublic) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(if (isPublic) UiR.string.notes_public else UiR.string.notes_private),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (note.content.isNotEmpty()) {
                SavedNoteText(text = note.content, isEnabled = isEnabled)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth(),
            ) {
                note.color?.let(::highlightRgbOrNull)?.let { rgb ->
                    val dotColor = MaterialTheme.readerColorScheme.mixedHighlightColor(Color(0xFF000000L or rgb))
                    Box(
                        modifier =
                            Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .testTag("saved_note_color"),
                    )
                }
                note.createdTime?.let(::noteTimeMillis)?.let { createdMillis -> NoteAge(createdMillis) }
            }
        }
    }
}

/**
 * A saved note's [text], cut off at six lines. When it runs past six lines, a More button expands it in place and
 * becomes Less, which collapses it again, without opening the note for editing. The text's height animates between
 * the two, carrying the button with it; while collapsing, the full text stays visible behind the shrinking edge and
 * the ellipsis appears once the note has shrunk to six lines. A note that stops running past six lines, such as when
 * the drawer widens, returns to collapsed with no button. The button works only while [isEnabled] and fades to half
 * opacity otherwise, and both states survive activity recreation.
 */
@Composable
internal fun SavedNoteText(
    text: String,
    isEnabled: Boolean,
) {
    var isExpanded by rememberSaveable(text) { mutableStateOf(false) }
    var isOverflowing by rememberSaveable(text) { mutableStateOf(false) }
    var isClamped by remember(text) { mutableStateOf(!isExpanded) }
    var collapsedHeightPx by remember(text) { mutableIntStateOf(0) }
    val collapsingHeightModifier =
        if (!isExpanded && !isClamped) {
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, minOf(placeable.height, collapsedHeightPx)) { placeable.place(0, 0) }
            }
        } else {
            Modifier
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                .padding(12.dp),
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = if (isClamped) SAVED_NOTE_COLLAPSED_MAX_LINES else Int.MAX_VALUE,
            overflow = if (isClamped) TextOverflow.Ellipsis else TextOverflow.Clip,
            modifier =
                Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        if (!isExpanded && !isClamped && placeable.height <= collapsedHeightPx) {
                            isClamped = true
                        }
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }.animateContentSize()
                    .then(collapsingHeightModifier),
            onTextLayout = { layout ->
                if (layout.lineCount >= SAVED_NOTE_COLLAPSED_MAX_LINES) {
                    collapsedHeightPx = layout.getLineBottom(SAVED_NOTE_COLLAPSED_MAX_LINES - 1).roundToInt()
                }
                if (isClamped) {
                    isOverflowing = layout.hasVisualOverflow
                } else if (layout.lineCount <= SAVED_NOTE_COLLAPSED_MAX_LINES) {
                    isExpanded = false
                    isClamped = true
                    isOverflowing = false
                }
            },
        )
        if (isOverflowing) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(enabled = isEnabled, role = Role.Button) {
                            isExpanded = !isExpanded
                            if (isExpanded) {
                                isClamped = false
                            }
                        },
            ) {
                Text(
                    text = stringResource(if (isExpanded) UiR.string.show_less else UiR.string.show_more),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (isEnabled) 1f else 0.5f),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * How long ago [createdMillis] was, abbreviated as the platform formats it, such as "3 hr. ago", and refreshed every
 * minute as the Swift SDK does. Accessibility services read it unabbreviated, such as "3 hours ago".
 */
@Composable
private fun NoteAge(createdMillis: Long) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DateUtils.MINUTE_IN_MILLIS)
            nowMillis = System.currentTimeMillis()
        }
    }
    val spokenAge = DateUtils.getRelativeTimeSpanString(createdMillis, nowMillis, DateUtils.MINUTE_IN_MILLIS).toString()
    Text(
        text =
            DateUtils
                .getRelativeTimeSpanString(
                    createdMillis,
                    nowMillis,
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ).toString(),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { contentDescription = spokenAge },
    )
}

/**
 * The epoch milliseconds of an ISO 8601 [text] the server sent, such as `2026-11-27T13:08:52.204Z`, with or without
 * fractional seconds and reading a missing offset as UTC, or null when it is not one. Parsed by hand because
 * `java.time` needs API 26.
 */
internal fun noteTimeMillis(text: String): Long? {
    val match = noteTimeRegex.matchEntire(text) ?: return null
    val (year, month, day, hour, minute, second, fraction, offset) = match.destructured
    val zoneId =
        if (offset.isEmpty() ||
            offset == "Z"
        ) {
            "UTC"
        } else {
            "GMT" + offset.replace(Regex("(\\d{2})(\\d{2})$"), "$1:$2")
        }
    val calendar = Calendar.getInstance(TimeZone.getTimeZone(zoneId))
    calendar.clear()
    calendar.set(year.toInt(), month.toInt() - 1, day.toInt(), hour.toInt(), minute.toInt(), second.toInt())
    return calendar.timeInMillis + fraction.padEnd(3, '0').take(3).toLong()
}
