package com.youversion.platform.reader.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.reader.domain.NoteDraft
import com.youversion.platform.reader.domain.NoteView
import com.youversion.platform.reader.domain.NoteViewKey
import com.youversion.platform.reader.icons.BookmarkIcon
import com.youversion.platform.ui.theme.readerColorScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import com.youversion.platform.ui.R as UiR

private const val NOTE_TEXT_MAX_LINES = 6
internal val NoteSheetInset = 24.dp
private val EditEnterRise = 8.dp

/** A kind of view on a passage, naming the composer or list whose scroll position the sheet restores. */
private data class NoteViewPlace(
    val view: NoteView,
    val references: List<BibleReference>,
)

/** Saves a [NoteViewPlace] as its view's name and its passage as JSON. */
private val NoteViewPlaceSaver: Saver<NoteViewPlace, Any> =
    listSaver(
        save = { listOf(it.view.name, Json.encodeToString(it.references)) },
        restore = { NoteViewPlace(NoteView.valueOf(it[0]), Json.decodeFromString(it[1])) },
    )

/**
 * The notes sheet for [draft], showing one of three views in place as [NoteDraft.view] changes. The incoming view
 * fades in as the one it replaces leaves at once and the sheet's height eases to fit; the edit view's fields also rise
 * into place.
 *
 * The composer shows the passage, a Private/Public control, a text field, the highlight colors in palette order, and
 * Cancel and Save, all scrolling together, and lists the notes already saved on the passage until the reader types,
 * dropping them at once when the reader does. The list of saved notes, which a tapped note marker opens, shows the
 * passage and Close, kept in place, over the same notes. Each note is titled with the passage [noteReferenceTitle]
 * gives for its attachment; while the list is empty, once the last deleted note has slid away, it alone shows a
 * progress indicator, or an error once the notes could not be refreshed. Tapping a saved note calls [onEditSavedNote]
 * with the view's [NoteDraft.viewKey] and its field's text, so a change the field has yet to report counts; while
 * [NoteDraft.showsReplaceConfirmation], the reader is asked to replace unsaved changes with that note, through
 * [onConfirmReplace], or to keep them, through [onCancelReplace]. Swiping a saved note toward the start reveals its
 * Delete button, which, like its accessibility action, calls [onDeleteSavedNote] once the reader confirms; a deleted
 * note slides away and the rest close the gap. Without [hasSavedNoteActions], saved notes can only be read.
 *
 * The edit view shows Back and Close, kept in place, over the note's passage and Private/Public control, its text, the
 * highlight colors, and Delete and Save. Back and system Back call [onBack]; Delete, offered while the note is still listed, asks before it
 * calls [onDeleteSavedNote]. Save waits for a change. The delete confirmation says whether typed text is kept. The
 * edit view opens scrolled to the top. A composer or list without unsaved changes opens where the reader last scrolled
 * one of the same kind on the same passage, so Back returns to the note they opened; any other, such as the composer
 * that keeps the text of an edited note that was deleted or is gone from the server, opens at the top, so the kept
 * text shows.
 *
 * Swiping the sheet away, system Back outside the edit view, Close, and Cancel call [onDismissRequest] rather than
 * closing it, so the reader is asked before unsaved changes are lost; the sheet closes once the draft is gone. A hide
 * the sheet refuses, or one that ends with the draft still open, calls [onDismissRequest] once; later refusals call it
 * again only once the sheet has started back. The sheet starts back, expanding fully even from part way or off screen,
 * once no discard question is asked and its own animation has ended.
 *
 * Each field reports only its own change, so changes made before the sheet redraws cannot undo one another: the text
 * through [onContentChange] as the reader types, the visibility the reader chose through [onVisibilityChange], and the
 * color through [onColorChange]. Each names the [NoteDraft.viewKey] of the view it was made in. Each opening of a saved
 * note, and the view the reader leaves it for, is a new view with its own text, so it never shows text from a view of
 * the same kind that is still leaving. Save, Back, Close, Cancel and the edit view's system Back first report the enabled
 * view's text, so they see a change the field has yet to report, such as a keyboard's undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BibleReaderNoteComposerSheet(
    draft: NoteDraft,
    hasSavedNoteActions: Boolean,
    noteReferenceTitle: (List<BibleReference>) -> String,
    onContentChange: (viewKey: NoteViewKey, content: String) -> Unit,
    onVisibilityChange: (viewKey: NoteViewKey, isPublic: Boolean) -> Unit,
    onColorChange: (viewKey: NoteViewKey, hexColor: String?) -> Unit,
    onSave: () -> Unit,
    onEditSavedNote: (viewKey: NoteViewKey, content: String, note: Note) -> Unit,
    onConfirmReplace: () -> Unit,
    onCancelReplace: () -> Unit,
    onDeleteSavedNote: (Note) -> Unit,
    onBack: () -> Unit,
    onDismissRequest: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onCancelDiscard: () -> Unit,
    onDismissSaveError: () -> Unit,
) {
    val currentDraft by rememberUpdatedState(draft)
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    var isReturnDue by remember { mutableStateOf(false) }

    fun requestDismissalOnce() {
        if (!isReturnDue) {
            isReturnDue = true
            currentOnDismissRequest()
        }
    }
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { value ->
                val isKeptOpen = value == SheetValue.Hidden && (currentDraft.hasChanges || currentDraft.isBusy)
                if (isKeptOpen) requestDismissalOnce()
                !isKeptOpen
            },
        )
    var noteToDelete by remember { mutableStateOf<Note?>(null) }
    var swipedNoteId by remember { mutableStateOf<String?>(null) }
    var originScrollPosition by rememberSaveable { mutableIntStateOf(0) }
    var originPlace by rememberSaveable(stateSaver = NoteViewPlaceSaver) {
        mutableStateOf(NoteViewPlace(draft.view, draft.references))
    }
    LaunchedEffect(noteToDelete, draft.savedNotes) {
        if (noteToDelete?.let(draft::isListed) == false) noteToDelete = null
    }
    LaunchedEffect(draft.isBusy) {
        if (!draft.isBusy) swipedNoteId = null
    }
    LaunchedEffect(sheetState) {
        while (true) {
            snapshotFlow {
                isReturnDue && !currentDraft.showsDiscardConfirmation && sheetState.hasExpandedState &&
                    !sheetState.isAnimationRunning
            }.first { it }
            isReturnDue = false
            try {
                sheetState.show()
            } catch (cancellation: CancellationException) {
                ensureActive()
            }
        }
    }

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = ::requestDismissalOnce,
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.testTag("note_composer_sheet"),
    ) {
        AnimatedContent(
            targetState = draft,
            contentKey = { it.viewKey },
            transitionSpec = { noteSheetViewTransform() },
            label = "note_sheet_view",
        ) { shown ->
            val isShown = transition.targetState == EnterExitState.Visible
            val isEnabled = isShown && !shown.isBusy
            val textState = remember { TextFieldState(shown.content, TextRange(shown.content.length)) }

            fun afterReportingText(action: () -> Unit): () -> Unit =
                {
                    if (isEnabled) onContentChange(shown.viewKey, textState.text.toString())
                    action()
                }
            BackHandler(enabled = isShown && shown.view == NoteView.EDIT, onBack = afterReportingText(onBack))
            val place = NoteViewPlace(shown.view, shown.references)
            val scrollState =
                rememberScrollState(if (place == originPlace && !shown.hasChanges) originScrollPosition else 0)
            val riseOffsetPx = with(LocalDensity.current) { EditEnterRise.roundToPx() }
            LaunchedEffect(scrollState.isScrollInProgress) {
                if (scrollState.isScrollInProgress) swipedNoteId = null
            }
            LaunchedEffect(scrollState, isShown, place) {
                if (isShown && shown.view != NoteView.EDIT) {
                    originPlace = place
                    snapshotFlow { scrollState.value }.collect { originScrollPosition = it }
                }
            }
            Column(modifier = Modifier.hiddenOnceLeaving(this)) {
                if (shown.view == NoteView.SAVED_NOTES) {
                    SavedNotesHeader(
                        referenceTitle = shown.referenceTitle,
                        isEnabled = isEnabled,
                        onClose = onDismissRequest,
                    )
                } else if (shown.view == NoteView.EDIT) {
                    NoteEditorHeader(
                        isEnabled = isEnabled,
                        onBack = afterReportingText(onBack),
                        onClose = afterReportingText(onDismissRequest),
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .then(
                                if (shown.view == NoteView.EDIT) {
                                    Modifier.animateEnterExit(
                                        enter = slideInVertically(noteSheetTween()) { riseOffsetPx },
                                        exit = ExitTransition.None,
                                    )
                                } else {
                                    Modifier
                                },
                            ).verticalScroll(scrollState)
                            .padding(
                                top =
                                    when (shown.view) {
                                        NoteView.COMPOSER -> 0.dp
                                        NoteView.SAVED_NOTES -> 16.dp
                                        NoteView.EDIT -> 12.dp
                                    },
                                bottom = 16.dp,
                            ),
                ) {
                    if (shown.view == NoteView.COMPOSER) {
                        NoteComposerHeader(
                            referenceTitle = shown.referenceTitle,
                            isPublic = shown.isPublic,
                            isEnabled = isEnabled,
                            onToggleVisibility = { onVisibilityChange(shown.viewKey, !shown.isPublic) },
                        )
                        NoteComposer(
                            draft = shown,
                            textState = textState,
                            isEnabled = isEnabled,
                            onContentChange = { onContentChange(shown.viewKey, it) },
                            onColorChange = { onColorChange(shown.viewKey, it) },
                            onSave = afterReportingText(onSave),
                            onCancel = afterReportingText(onDismissRequest),
                        )
                    } else if (shown.view == NoteView.EDIT) {
                        NoteEditor(
                            draft = shown,
                            referenceTitle =
                                shown.editingReferences?.let(noteReferenceTitle) ?: shown.referenceTitle,
                            textState = textState,
                            isEnabled = isEnabled,
                            isSettled = transition.currentState == EnterExitState.Visible,
                            onContentChange = { onContentChange(shown.viewKey, it) },
                            onVisibilityChange = { onVisibilityChange(shown.viewKey, it) },
                            onColorChange = { onColorChange(shown.viewKey, it) },
                            onSave = afterReportingText(onSave),
                            onDelete = { noteToDelete = shown.editingNote },
                        )
                    }
                    if (shown.view != NoteView.EDIT) {
                        SavedNotesSection(
                            draft = shown,
                            isShown = shown.showsSavedNotes,
                            noteReferenceTitle = noteReferenceTitle,
                            isEnabled = isEnabled,
                            isInteractive = hasSavedNoteActions,
                            swipedNoteId = swipedNoteId,
                            onSwipe = { swipedNoteId = it },
                            onEdit = { note -> onEditSavedNote(shown.viewKey, textState.text.toString(), note) },
                            onDelete = { noteToDelete = it },
                        ) {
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
                                    modifier =
                                        Modifier
                                            .padding(horizontal = NoteSheetInset)
                                            .semantics { liveRegion = LiveRegionMode.Assertive },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (draft.showsReplaceConfirmation) {
        ConfirmationDialog(
            title = stringResource(UiR.string.notes_replace_title),
            message = stringResource(UiR.string.notes_replace_message),
            confirmLabel = stringResource(UiR.string.notes_replace),
            onConfirm = onConfirmReplace,
            onCancel = onCancelReplace,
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
            onCancel = {
                noteToDelete = null
                swipedNoteId = null
            },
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

/** A new note's passage under Save, with its Private/Public control. */
@Composable
private fun NoteComposerHeader(
    referenceTitle: String,
    isPublic: Boolean,
    isEnabled: Boolean,
    onToggleVisibility: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .padding(horizontal = NoteSheetInset),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = BookmarkIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp),
            )
            Column {
                Text(
                    text = stringResource(UiR.string.notes_save),
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = referenceTitle,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.readerColorScheme.readerTextMutedColor,
                )
            }
        }
        NoteVisibilityPill(isPublic = isPublic, isEnabled = isEnabled, onToggle = onToggleVisibility)
    }
}

/** A new note's text in [textState], the highlight colors, and Cancel and Save. */
@Composable
private fun NoteComposer(
    draft: NoteDraft,
    textState: TextFieldState,
    isEnabled: Boolean,
    onContentChange: (String) -> Unit,
    onColorChange: (hexColor: String?) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(horizontal = NoteSheetInset),
    ) {
        NoteTextField(
            state = textState,
            isEnabled = isEnabled,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            onContentChange = onContentChange,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).alpha(if (isEnabled) 1f else 0.5f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NoteColorSwatches(draft = draft, isEnabled = isEnabled, onColorChange = onColorChange)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            TextButton(
                onClick = onCancel,
                enabled = isEnabled,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        disabledContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
            ) {
                Text(stringResource(UiR.string.cancel), fontSize = 16.sp, lineHeight = 24.sp)
            }
            Spacer(modifier = Modifier.weight(1f))
            NoteSaveButton(draft = draft, isEnabled = isEnabled, onSave = onSave)
        }
    }
}

/** The edit view's header: Back, the Edit title and Close, over a divider. */
@Composable
private fun NoteEditorHeader(
    isEnabled: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            IconButton(onClick = onBack, enabled = isEnabled, modifier = Modifier.testTag("note_back_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(UiR.string.back),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(UiR.string.notes_edit),
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            NoteCloseButton(isEnabled = isEnabled, onClose = onClose)
        }
        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outline)
    }
}

/**
 * A saved note being edited: a card with its passage, visibility, text in [textState] and highlight colors, then
 * Delete, while [NoteDraft.isEditingNoteDeletable], and Save. The text field takes focus once the view has [isSettled]
 * in place, so the keyboard does not rise while the sheet is still changing height.
 */
@Composable
private fun NoteEditor(
    draft: NoteDraft,
    referenceTitle: String,
    textState: TextFieldState,
    isEnabled: Boolean,
    isSettled: Boolean,
    onContentChange: (String) -> Unit,
    onVisibilityChange: (isPublic: Boolean) -> Unit,
    onColorChange: (hexColor: String?) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(draft.editingNote?.id, isSettled) {
        if (isSettled) focusRequester.requestFocus()
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = NoteSheetInset),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = referenceTitle,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                NoteVisibilityPill(
                    isPublic = draft.isPublic,
                    isEnabled = isEnabled,
                    onToggle = { onVisibilityChange(!draft.isPublic) },
                )
            }
            NoteTextField(
                state = textState,
                isEnabled = isEnabled,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                onContentChange = onContentChange,
                modifier = Modifier.focusRequester(focusRequester),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.alpha(if (isEnabled) 1f else 0.5f),
            ) {
                NoteColorSwatches(draft = draft, isEnabled = isEnabled, onColorChange = onColorChange)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            if (draft.isEditingNoteDeletable) {
                TextButton(
                    onClick = onDelete,
                    enabled = isEnabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("note_delete_button"),
                ) {
                    Text(stringResource(UiR.string.notes_delete), fontSize = 16.sp, lineHeight = 24.sp)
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = NoteSheetInset, end = 16.dp),
    ) {
        Icon(
            imageVector = BookmarkIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = referenceTitle,
            fontSize = 16.sp,
            lineHeight = 20.sp,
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
            modifier = Modifier.size(16.dp),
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
        Text(stringResource(UiR.string.notes_save), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
    }
}

/** The highlight colors in palette order, each choosing that color for [draft], or clearing it when chosen. */
@Composable
private fun NoteColorSwatches(
    draft: NoteDraft,
    isEnabled: Boolean,
    onColorChange: (hexColor: String?) -> Unit,
) {
    HighlightColor.entries.forEach { highlightColor ->
        val isSelected = draft.hasColor(highlightColor.hexColor)
        HighlightColorButton(
            swatch = HighlightSwatch(highlightColor.hexColor, highlightColor, isSelected),
            contentDescription = stringResource(highlightColor.nameResId),
            onClick = {
                if (isEnabled) {
                    onColorChange(highlightColor.hexColor.takeUnless { isSelected })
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

/**
 * A note's text field, editing [state] and reporting its text through [onContentChange] only while [isEnabled]: at
 * once as the reader types, so Save, Close or Back right after typing sees the new text, and whenever the text changes
 * in any other way, as a keyboard's undo does. Once enabled again, as after a failed save, it reports its text again.
 * A disabled field reports nothing, not even the text it holds as it is disabled with text selected. It is at most six
 * lines tall before it scrolls, and is labeled and shown empty with its placeholder.
 *
 * The field does not save its own copy of the text: the draft its text comes from survives a configuration change,
 * and a saved copy could be restored into a different draft, even another account's, once the draft it came from is
 * gone.
 */
@Composable
private fun NoteTextField(
    state: TextFieldState,
    isEnabled: Boolean,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textStyle =
        TextStyle(
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    val label = stringResource(UiR.string.notes_placeholder)
    val isCurrentlyEnabled by rememberUpdatedState(isEnabled)
    val currentOnContentChange by rememberUpdatedState(onContentChange)
    val reportsTyping = remember { InputTransformation { if (isCurrentlyEnabled) currentOnContentChange(toString()) } }
    LaunchedEffect(state, isEnabled) {
        if (isEnabled) snapshotFlow { state.text.toString() }.collect { currentOnContentChange(it) }
    }
    BasicTextField(
        state = state,
        enabled = isEnabled,
        inputTransformation = reportsTyping,
        textStyle = textStyle,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = NOTE_TEXT_MAX_LINES),
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { contentDescription = label }
                .testTag("note_content_field"),
        decorator = { innerTextField ->
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(16.dp),
                contentAlignment = Alignment.TopStart,
            ) {
                if (state.text.isEmpty()) {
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
