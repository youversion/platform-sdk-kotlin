package com.youversion.platform.reader

import com.youversion.platform.core.api.YouVersionNetworkException
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.notes.api.NoteChanges
import com.youversion.platform.core.notes.api.NotesApi
import com.youversion.platform.core.notes.domain.BibleChapterNotes
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteCreateRequest
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.core.notes.models.NoteUpdate
import com.youversion.platform.reader.BibleReaderViewModel.Action
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.NoteView
import com.youversion.platform.reader.domain.NoteViewKey
import com.youversion.platform.reader.domain.UserSettingsRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class, PlatformInternalApi::class)
class BibleReaderViewModelNotesTests {
    private val chapter = BibleReference(versionId = 111, bookUSFM = "JHN", chapter = 3)
    private val verse1 = BibleReference(111, "JHN", 3, 1)
    private val verse2 = BibleReference(111, "JHN", 3, 2)
    private val verse7 = BibleReference(111, "JHN", 3, 7)

    private var isSignedIn = true
    private var hasWriteNotes = true
    private var isSignInEnabled = true
    private val sessionId = MutableStateFlow<String?>("user:a")
    private val createdRequests = mutableListOf<NoteCreateRequest>()
    private var createNote: suspend (NoteCreateRequest) -> Unit = {}
    private val updates = mutableListOf<Pair<String, NoteUpdate>>()
    private var updateNote: suspend () -> Unit = {}
    private val deletedIds = mutableListOf<String>()
    private var deleteNote: suspend () -> Unit = {}
    private val savedNote =
        Note(
            id = "n1",
            title = "Kept title",
            content = "Born again",
            color = "FFEC5B",
            references = listOf(BibleReference(111, "JHN", 3, 1, 2)),
            languageTag = "en",
            tags = listOf("faith"),
            status = NoteStatus.PUBLIC,
            createdTime = null,
            updatedTime = null,
        )
    private val otherNote =
        Note("n2", null, "Wind", null, listOf(verse7), null, null, NoteStatus.PRIVATE, null, null)
    private val loadedNotes = MutableStateFlow<BibleChapterNotes?>(null)
    private lateinit var highlightsRepository: BibleHighlightsRepository
    private lateinit var bibleReaderRepository: BibleReaderRepository
    private lateinit var userSettingsRepository: UserSettingsRepository
    private lateinit var notesApi: NotesApi
    private lateinit var viewModel: BibleReaderViewModel

    private val state get() = viewModel.state.value
    private val viewKey: NoteViewKey
        get() = assertNotNull(state.noteDraft).viewKey

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        bibleReaderRepository = mockk(relaxed = true)
        every { bibleReaderRepository.produceBibleReference(any()) } returns chapter
        every { bibleReaderRepository.highlightRequest } returns null
        userSettingsRepository = mockk(relaxed = true)
        every { userSettingsRepository.readerLineSpacingFraction } returns null
        highlightsRepository = mockk(relaxed = true) { every { highlights } returns MutableStateFlow(emptyList()) }
        notesApi = mockk()
        coEvery { notesApi.createNote(any()) } coAnswers {
            val request = firstArg<NoteCreateRequest>()
            createdRequests += request
            createNote(request)
            mockk()
        }
        coEvery { notesApi.updateNote(any(), any()) } coAnswers {
            updates += firstArg<String>() to secondArg<NoteUpdate>()
            updateNote()
            mockk()
        }
        coEvery { notesApi.deleteNote(any()) } coAnswers {
            deletedIds += firstArg<String>()
            deleteNote()
        }
        viewModel = buildViewModel { loadedNotes }
    }

    private fun buildViewModel(chapterNotes: (BibleReference) -> Flow<BibleChapterNotes?>) =
        BibleReaderViewModel(
            bibleReference = null,
            fontDefinitionProvider = null,
            bibleVersionRepository = mockk(relaxed = true),
            bibleReaderRepository = bibleReaderRepository,
            userSettingsRepository = userSettingsRepository,
            bibleChapterRepository = mockk(relaxed = true),
            languageRepository = mockk(relaxed = true),
            bibleHighlightsRepository = highlightsRepository,
            copyManager = mockk(relaxed = true),
            shareManager = mockk(relaxed = true),
            isSignedIn = { isSignedIn },
            hasHighlightsPermission = { true },
            hasWriteNotesPermission = { hasWriteNotes },
            isSignInEnabled = { isSignInEnabled },
            notesApi = notesApi,
            chapterNotes = chapterNotes,
            hasValidToken = { true },
            currentSessionId = { sessionId.value },
            sessionIdChanges = sessionId,
        )

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun load(
        vararg notes: Note,
        sessionId: String? = "user:a",
        chapter: BibleReference = this.chapter,
        changeCount: Int = NoteChanges.changeCount.value,
        hasLoadFailed: Boolean = false,
    ) {
        loadedNotes.value =
            BibleChapterNotes(
                chapter,
                sessionId,
                notes.toList(),
                changeCount = changeCount,
                hasLoadFailed = hasLoadFailed,
            )
    }

    private fun select(vararg references: BibleReference) {
        references.forEach { viewModel.onAction(Action.OnVerseTap(it)) }
    }

    private fun editFields(
        content: String,
        isPublic: Boolean,
        hexColor: String?,
    ) {
        viewModel.onAction(Action.UpdateNoteContent(viewKey, content))
        viewModel.onAction(Action.UpdateNoteVisibility(viewKey, isPublic))
        viewModel.onAction(Action.UpdateNoteColor(viewKey, hexColor))
    }

    private fun openSavedNote(note: Note) {
        val draft = assertNotNull(state.noteDraft)
        viewModel.onAction(Action.EditSavedNote(draft.viewKey, draft.content, note))
    }

    private fun askToReplaceWith(note: Note) {
        load(savedNote, otherNote)
        select(verse1, verse7)
        viewModel.onAction(Action.StartNote)
        editFields("typed", isPublic = false, hexColor = null)
        openSavedNote(note)
    }

    @Test
    fun `opening a saved note over unsaved changes asks first and edits it once the reader agrees`() {
        askToReplaceWith(savedNote)

        val asking = assertNotNull(state.noteDraft)
        assertTrue(asking.showsReplaceConfirmation)
        assertNull(asking.editingNote)
        assertEquals("typed", asking.content)

        viewModel.onAction(Action.ConfirmReplaceNote)

        val editing = assertNotNull(state.noteDraft)
        assertEquals(savedNote, editing.editingNote)
        assertEquals("Born again", editing.content)
        assertFalse(editing.showsReplaceConfirmation)
        assertNull(editing.pendingQuestion)
    }

    @Test
    fun `cancelling the replace keeps the unsaved changes`() {
        askToReplaceWith(savedNote)

        viewModel.onAction(Action.CancelReplaceNote)

        val kept = assertNotNull(state.noteDraft)
        assertFalse(kept.showsReplaceConfirmation)
        assertNull(kept.editingNote)
        assertEquals("typed", kept.content)
    }

    @Test
    fun `opening a saved note counts text the field had yet to report`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.EditSavedNote(viewKey, "unreported", savedNote))

        val asking = assertNotNull(state.noteDraft)
        assertEquals("unreported", asking.content)
        assertTrue(asking.showsReplaceConfirmation)

        viewModel.onAction(Action.CancelReplaceNote)
        viewModel.onAction(Action.EditSavedNote(viewKey, "", savedNote))

        assertEquals(savedNote, assertNotNull(state.noteDraft).editingNote)
    }

    @Test
    fun `opening a saved note from a view that is no longer shown does nothing`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        val composerKey = viewKey
        openSavedNote(savedNote)
        viewModel.onAction(Action.RequestNoteBack)

        viewModel.onAction(Action.EditSavedNote(composerKey, "stale", savedNote))

        val draft = assertNotNull(state.noteDraft)
        assertNull(draft.editingNote)
        assertEquals("", draft.content)
        assertFalse(draft.showsReplaceConfirmation)
    }

    @Test
    fun `the replace question goes once a refresh no longer lists its note and stays gone when it returns`() {
        askToReplaceWith(savedNote)

        load(otherNote)
        val refreshed = assertNotNull(state.noteDraft)
        assertFalse(refreshed.showsReplaceConfirmation)
        assertNull(refreshed.pendingQuestion)

        load(savedNote, otherNote)
        assertFalse(assertNotNull(state.noteDraft).showsReplaceConfirmation)
        viewModel.onAction(Action.ConfirmReplaceNote)
        assertNull(assertNotNull(state.noteDraft).editingNote)
        assertEquals("typed", assertNotNull(state.noteDraft).content)
    }

    @Test
    fun `confirming a replace once the reader can neither write notes nor sign in stops asking and keeps the draft`() {
        askToReplaceWith(savedNote)
        hasWriteNotes = false
        isSignInEnabled = false

        viewModel.onAction(Action.ConfirmReplaceNote)

        val draft = assertNotNull(state.noteDraft)
        assertNull(draft.editingNote)
        assertEquals("typed", draft.content)
        assertFalse(draft.showsReplaceConfirmation)
    }

    @Test
    fun `saving while asked a question once the reader can neither write notes nor sign in shows only the error`() {
        askToReplaceWith(savedNote)
        hasWriteNotes = false
        isSignInEnabled = false

        viewModel.onAction(Action.SaveNote)

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsSaveError)
        assertNull(draft.pendingQuestion)
        assertEquals("typed", draft.content)
    }

    @Test
    fun `deleting while asked a question once the reader can neither write notes nor sign in changes nothing`() {
        askToReplaceWith(savedNote)
        hasWriteNotes = false
        isSignInEnabled = false

        viewModel.onAction(Action.DeleteSavedNote(otherNote))

        val draft = assertNotNull(state.noteDraft)
        assertFalse(draft.isDeleting)
        assertFalse(draft.showsSaveError)
        assertTrue(draft.showsReplaceConfirmation)
        assertTrue(draft.isListed(otherNote))
        assertEquals("typed", draft.content)
    }

    @Test
    fun `a card tap and a dismissal in one frame ask only the later question`() {
        askToReplaceWith(savedNote)

        viewModel.onAction(Action.RequestDismissNote)

        val discarding = assertNotNull(state.noteDraft)
        assertTrue(discarding.showsDiscardConfirmation)
        assertFalse(discarding.showsReplaceConfirmation)

        openSavedNote(savedNote)

        val replacing = assertNotNull(state.noteDraft)
        assertTrue(replacing.showsReplaceConfirmation)
        assertFalse(replacing.showsDiscardConfirmation)
    }

    @Test
    fun `answering the discard question leaves the replace question asked`() {
        askToReplaceWith(savedNote)

        viewModel.onAction(Action.ConfirmDiscardNote)
        viewModel.onAction(Action.CancelDiscardNote)

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsReplaceConfirmation)
        assertEquals("typed", draft.content)
    }

    @Test
    fun `answering the replace question leaves the discard question asked`() {
        askToReplaceWith(savedNote)
        viewModel.onAction(Action.RequestDismissNote)

        viewModel.onAction(Action.ConfirmReplaceNote)
        viewModel.onAction(Action.CancelReplaceNote)

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsDiscardConfirmation)
        assertNull(draft.editingNote)
        viewModel.onAction(Action.ConfirmDiscardNote)
        assertNull(state.noteDraft)
    }

    @Test
    fun `the replace question goes once the draft has no unsaved changes and stays gone when they return`() {
        askToReplaceWith(savedNote)

        viewModel.onAction(Action.UpdateNoteContent(viewKey, ""))
        assertFalse(assertNotNull(state.noteDraft).showsReplaceConfirmation)

        viewModel.onAction(Action.UpdateNoteContent(viewKey, "typed again"))
        assertFalse(assertNotNull(state.noteDraft).showsReplaceConfirmation)
    }

    @Test
    fun `the discard question goes once the draft has no unsaved changes`() {
        select(verse1)
        viewModel.onAction(Action.StartNote)
        editFields("typed", isPublic = false, hexColor = null)
        viewModel.onAction(Action.RequestDismissNote)

        viewModel.onAction(Action.UpdateNoteContent(viewKey, ""))
        assertFalse(assertNotNull(state.noteDraft).showsDiscardConfirmation)

        viewModel.onAction(Action.UpdateNoteContent(viewKey, "typed again"))
        viewModel.onAction(Action.ConfirmDiscardNote)
        assertEquals("typed again", assertNotNull(state.noteDraft).content)
    }

    @Test
    fun `starting a save ends the question, and a failed save does not ask it again`() {
        val response = CompletableDeferred<Unit>()
        createNote = { response.await() }
        askToReplaceWith(savedNote)

        viewModel.onAction(Action.SaveNote)
        assertFalse(assertNotNull(state.noteDraft).showsReplaceConfirmation)

        response.completeExceptionally(IllegalStateException("offline"))
        val failed = assertNotNull(state.noteDraft)
        assertTrue(failed.showsSaveError)
        assertFalse(failed.showsReplaceConfirmation)
    }

    @Test
    fun `starting a delete ends the question`() {
        deleteNote = { awaitCancellation() }
        askToReplaceWith(savedNote)
        viewModel.onAction(Action.RequestDismissNote)

        viewModel.onAction(Action.DeleteSavedNote(otherNote))

        val deleting = assertNotNull(state.noteDraft)
        assertTrue(deleting.isDeleting)
        assertFalse(deleting.showsDiscardConfirmation)
    }

    @Test
    fun `a draft held for sign-in reopens without its question`() {
        askToReplaceWith(savedNote)
        hasWriteNotes = false

        viewModel.onAction(Action.SaveNote)
        assertNull(state.noteDraft)
        assertTrue(state.shouldStartNoteSignIn)

        hasWriteNotes = true
        viewModel.onAction(Action.NoteSignInCompleted)

        val reopened = assertNotNull(state.noteDraft)
        assertEquals("typed", reopened.content)
        assertFalse(reopened.showsReplaceConfirmation)
    }

    @Test
    fun `opening a saved note does nothing once the reader can neither write notes nor sign in`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        hasWriteNotes = false
        isSignInEnabled = false

        viewModel.onAction(Action.EditSavedNote(viewKey, "typed", savedNote))

        val draft = assertNotNull(state.noteDraft)
        assertEquals("", draft.content)
        assertFalse(draft.showsReplaceConfirmation)
    }

    @Test
    fun `each note update changes only its own field`() {
        select(verse1)
        viewModel.onAction(Action.StartNote)

        viewModel.onAction(Action.UpdateNoteContent(viewKey, "Born again"))
        viewModel.onAction(Action.UpdateNoteVisibility(viewKey, true))
        viewModel.onAction(Action.UpdateNoteColor(viewKey, "ffec5b"))
        assertEquals("Born again", state.noteDraft?.content)
        assertEquals(true, state.noteDraft?.isPublic)
        assertEquals("ffec5b", state.noteDraft?.hexColor)

        viewModel.onAction(Action.UpdateNoteColor(viewKey, null))
        viewModel.onAction(Action.UpdateNoteVisibility(viewKey, false))

        val draft = assertNotNull(state.noteDraft)
        assertEquals("Born again", draft.content)
        assertFalse(draft.isPublic)
        assertNull(draft.hexColor)
    }

    @Test
    fun `a field change from a view that is no longer open is ignored`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        val composerKey = viewKey
        openSavedNote(savedNote)
        val editKey = viewKey

        viewModel.onAction(Action.UpdateNoteContent(composerKey, "Typed"))
        viewModel.onAction(Action.UpdateNoteVisibility(composerKey, false))
        viewModel.onAction(Action.UpdateNoteColor(composerKey, "b4ffc1"))
        assertFalse(assertNotNull(state.noteDraft).hasChanges)
        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.UpdateNoteContent(editKey, "Edited"))
        viewModel.onAction(Action.UpdateNoteVisibility(editKey, true))
        viewModel.onAction(Action.UpdateNoteColor(editKey, "ffec5b"))

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, draft.view)
        assertFalse(draft.hasChanges)
    }

    @Test
    fun `opens the composer for a nonconsecutive selection and closes the action sheet`() {
        select(verse7, verse2, verse1)

        viewModel.onAction(Action.StartNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(listOf(BibleReference(111, "JHN", 3, 1, 2), verse7), draft.references)
        assertEquals("user:a", draft.sessionId)
        assertFalse(state.showsVerseActionSheet)
        assertEquals(setOf(verse1, verse2, verse7), state.selectedVerses)
    }

    @Test
    fun `a failed save keeps the draft and retries with the same request id`() {
        createNote = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR) }
        select(verse1)
        viewModel.onAction(Action.StartNote)
        editFields(content = "Born again", isPublic = true, hexColor = "ffec5b")

        viewModel.onAction(Action.SaveNote)

        val failed = assertNotNull(state.noteDraft)
        assertTrue(failed.showsSaveError)
        assertFalse(failed.isSaving)
        assertEquals("Born again", failed.content)

        createNote = {}
        viewModel.onAction(Action.DismissNoteSaveError)
        viewModel.onAction(Action.SaveNote)

        assertEquals(2, createdRequests.size)
        assertEquals(createdRequests[0].requestId, createdRequests[1].requestId)
        assertEquals(NoteStatus.PUBLIC, createdRequests[1].status)
        assertEquals("ffec5b", createdRequests[1].color)
        assertNull(state.noteDraft)
        assertTrue(state.selectedVerses.isEmpty())
    }

    @Test
    fun `editing a draft after a failure saves under a new request id`() {
        createNote = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR) }
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.SaveNote)

        editFields(content = "text", isPublic = false, hexColor = null)
        viewModel.onAction(Action.SaveNote)

        assertEquals(2, createdRequests.size)
        assertTrue(createdRequests[0].requestId != createdRequests[1].requestId)
        assertEquals("", createdRequests[0].content)
    }

    @Test
    fun `a signed-in reader without the notes permission signs in again and resumes the same draft`() {
        hasWriteNotes = false
        select(verse1)

        viewModel.onAction(Action.StartNote)

        assertTrue(state.shouldStartNoteSignIn)
        assertFalse(state.shouldStartSignIn)
        assertNull(state.noteDraft)

        hasWriteNotes = true
        viewModel.onAction(Action.NoteSignInCompleted)

        assertFalse(state.shouldStartNoteSignIn)
        assertEquals(listOf(verse1), assertNotNull(state.noteDraft).references)
    }

    @Test
    fun `a sign-in that lands in another account does not resume the previous account's draft`() {
        hasWriteNotes = false
        select(verse1)
        viewModel.onAction(Action.StartNote)

        sessionId.value = "user:b"
        hasWriteNotes = true
        viewModel.onAction(Action.NoteSignInCompleted)

        assertNull(state.noteDraft)
        assertTrue(state.selectedVerses.isEmpty())
    }

    @Test
    fun `a sign-in that does not grant the notes permission returns the reader to their selection`() {
        hasWriteNotes = false
        select(verse1, verse7)
        viewModel.onAction(Action.StartNote)

        viewModel.onAction(Action.NoteSignInCompleted)

        assertNull(state.noteDraft)
        assertEquals(setOf(verse1, verse7), state.selectedVerses)
        assertTrue(state.showsVerseActionSheet)
    }

    @Test
    fun `a grant that lands after sign-in returns still opens the held draft`() {
        hasWriteNotes = false
        select(verse1, verse7)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.NoteSignInCompleted)

        hasWriteNotes = true
        viewModel.onAction(BibleReaderViewModel.Action.WriteNotesPermissionGranted)

        assertEquals(listOf(verse1, verse7), assertNotNull(state.noteDraft).references)
    }

    @Test
    fun `putting the selection down drops a draft still waiting on the grant`() {
        hasWriteNotes = false
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.NoteSignInCompleted)
        viewModel.onAction(Action.ClearVerseSelection)

        hasWriteNotes = true
        viewModel.onAction(BibleReaderViewModel.Action.WriteNotesPermissionGranted)

        assertNull(state.noteDraft)
    }

    @Test
    fun `a signed-out reader's draft goes to whoever signs in to continue it`() {
        isSignedIn = false
        hasWriteNotes = false
        sessionId.value = null
        select(verse1)

        viewModel.onAction(Action.StartNote)
        assertTrue(state.shouldStartSignIn)
        assertFalse(state.shouldStartNoteSignIn)

        isSignedIn = true
        hasWriteNotes = true
        sessionId.value = "user:b"
        viewModel.onAction(Action.SignInCompleted)

        assertEquals("user:b", assertNotNull(state.noteDraft).sessionId)
    }

    @Test
    fun `a signed-out draft stays with the first account even while its grant is pending`() {
        isSignedIn = false
        hasWriteNotes = false
        sessionId.value = null
        select(verse1)
        viewModel.onAction(Action.StartNote)
        isSignedIn = true
        sessionId.value = "user:a"
        viewModel.onAction(Action.SignInCompleted)

        isSignedIn = false
        sessionId.value = null
        isSignedIn = true
        hasWriteNotes = true
        sessionId.value = "user:b"
        viewModel.onAction(BibleReaderViewModel.Action.WriteNotesPermissionGranted)

        assertNull(state.noteDraft)
    }

    @Test
    fun `dismissing the sign-in prompt keeps the selection`() {
        isSignedIn = false
        sessionId.value = null
        select(verse2)
        viewModel.onAction(Action.StartNote)

        viewModel.onAction(Action.CancelSignIn)

        assertEquals(setOf(verse2), state.selectedVerses)
        assertTrue(state.showsVerseActionSheet)
        assertNull(state.noteDraft)
    }

    @Test
    fun `an account change drops the open draft and its save`() {
        val response = CompletableDeferred<Unit>()
        createNote = { response.await() }
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.SaveNote)
        assertTrue(assertNotNull(state.noteDraft).isSaving)

        sessionId.value = "user:b"
        response.complete(Unit)

        assertNull(state.noteDraft)
        assertTrue(state.selectedVerses.isEmpty())
    }

    @Test
    fun `dismissing asks to discard only when the draft has changes`() {
        select(verse1)
        viewModel.onAction(Action.StartNote)
        editFields(content = "", isPublic = false, hexColor = "b4ffc1")

        viewModel.onAction(Action.RequestDismissNote)
        assertTrue(assertNotNull(state.noteDraft).showsDiscardConfirmation)

        viewModel.onAction(Action.CancelDiscardNote)
        editFields(content = "", isPublic = false, hexColor = null)
        viewModel.onAction(Action.RequestDismissNote)

        assertNull(state.noteDraft)
        assertTrue(state.selectedVerses.isEmpty())
    }

    @Test
    fun `does nothing for a signed-out reader when sign-in is disabled`() {
        isSignedIn = false
        isSignInEnabled = false
        select(verse1)

        viewModel.onAction(Action.StartNote)

        assertNull(state.noteDraft)
        assertFalse(state.shouldStartSignIn)
        assertTrue(state.showsVerseActionSheet)
    }

    @Test
    fun `the open composer lists the notes loaded for its selection and keeps what was typed`() {
        select(verse1, verse2)
        viewModel.onAction(Action.StartNote)
        editFields("typed", isPublic = false, hexColor = null)

        load(savedNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(listOf(savedNote), draft.savedNotes)
        assertEquals("typed", draft.content)

        load()
        assertTrue(assertNotNull(state.noteDraft).savedNotes.isEmpty())
    }

    @Test
    fun `typing, choosing a color or visibility, and a busy save never filter the loaded notes again`() {
        val response = CompletableDeferred<Unit>()
        createNote = { response.await() }
        val notes =
            spyk(BibleChapterNotes(chapter, "user:a", listOf(savedNote), changeCount = NoteChanges.changeCount.value))
        loadedNotes.value = notes
        select(verse1)
        viewModel.onAction(Action.StartNote)
        assertEquals(listOf(savedNote), assertNotNull(state.noteDraft).savedNotes)
        clearMocks(notes, answers = false, recordedCalls = true, childMocks = false, exclusionRules = false)

        editFields("B", isPublic = true, hexColor = "ffec5b")
        viewModel.onAction(Action.UpdateNoteContent(viewKey, "Bo"))
        viewModel.onAction(Action.UpdateNoteContent(viewKey, "Born"))
        viewModel.onAction(Action.SaveNote)
        assertTrue(assertNotNull(state.noteDraft).isSaving)

        verify(exactly = 0) { notes.notes(any<Collection<BibleReference>>()) }
        assertEquals(listOf(savedNote), assertNotNull(state.noteDraft).savedNotes)
    }

    @Test
    fun `a held draft opened once the grant lands lists the notes loaded while it was held`() {
        hasWriteNotes = false
        select(verse1, verse7)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.NoteSignInCompleted)
        load(savedNote, otherNote)
        assertNull(state.noteDraft)

        hasWriteNotes = true
        viewModel.onAction(Action.WriteNotesPermissionGranted)

        assertEquals(listOf(savedNote, otherNote), assertNotNull(state.noteDraft).savedNotes)
    }

    @Test
    fun `a composer reopened on the same selection lists its notes again`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.RequestDismissNote)
        select(verse1)

        viewModel.onAction(Action.StartNote)

        assertEquals(listOf(savedNote), assertNotNull(state.noteDraft).savedNotes)
    }

    @Test
    fun `the open composer ignores notes loaded for another account or chapter`() {
        select(verse1)
        viewModel.onAction(Action.StartNote)
        load(savedNote)

        load(sessionId = "user:b")
        load(sessionId = null)
        load(chapter = BibleReference(versionId = 222, bookUSFM = "JHN", chapter = 3))
        loadedNotes.value = null

        assertEquals(listOf(savedNote), assertNotNull(state.noteDraft).savedNotes)
    }

    @Test
    fun `a composer without a session lists no notes loaded without one`() {
        sessionId.value = null
        select(verse1)
        viewModel.onAction(Action.StartNote)

        load(savedNote, sessionId = null)

        assertTrue(assertNotNull(state.noteDraft).savedNotes.isEmpty())
    }

    @Test
    fun `a failed save keeps the notes that loaded while it ran`() {
        val response = CompletableDeferred<Unit>()
        createNote = {
            response.await()
            throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR)
        }
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.SaveNote)

        load(savedNote)
        response.complete(Unit)

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsSaveError)
        assertFalse(draft.isSaving)
        assertEquals(listOf(savedNote), draft.savedNotes)
    }

    @Test
    fun `an edit to a note deleted elsewhere keeps the other notes that loaded while it saved`() {
        val response = CompletableDeferred<Unit>()
        val newNote = Note("n3", null, "New", null, listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        updateNote = {
            response.await()
            throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 }
        }
        editSavedNote()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")
        viewModel.onAction(Action.SaveNote)

        load(savedNote, otherNote, newNote)
        response.complete(Unit)

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsSaveError)
        assertFalse(draft.isSaving)
        assertNull(draft.editingNote)
        assertEquals(listOf(newNote), draft.savedNotes)
        assertEquals("Changed", draft.content)
    }

    @Test
    fun `the composer lists the saved notes until the reader types, and the list always does`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotes)

        editFields("typed", isPublic = false, hexColor = null)
        assertFalse(assertNotNull(state.noteDraft).showsSavedNotes)
        editFields("", isPublic = true, hexColor = "ffec5b")
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotes)

        viewModel.onAction(Action.RequestDismissNote)
        viewModel.onAction(Action.ConfirmDiscardNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotes)
        openSavedNote(savedNote)
        assertFalse(assertNotNull(state.noteDraft).showsSavedNotes)
    }

    @Test
    fun `editing a note that is no longer listed keeps what was typed`() {
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        editFields("typed", isPublic = false, hexColor = null)
        load()

        openSavedNote(savedNote)

        val draft = assertNotNull(state.noteDraft)
        assertNull(draft.editingNote)
        assertEquals("typed", draft.content)
    }

    @Test
    fun `an edit to a note deleted elsewhere lists the other notes on that note's passage`() {
        val verse2Note = Note("n4", null, "Two", null, listOf(verse2), null, null, NoteStatus.PRIVATE, null, null)
        updateNote = { throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 } }
        editSavedNote()
        editFields("Changed", isPublic = false, hexColor = null)
        viewModel.onAction(Action.SaveNote)

        load(savedNote, verse2Note)

        assertEquals(listOf(verse2Note), assertNotNull(state.noteDraft).savedNotes)
    }

    @Test
    fun `deleting a saved note a refresh replaced still deletes it`() {
        select(verse7)
        viewModel.onAction(Action.StartNote)
        load(otherNote)
        val refreshed =
            Note("n2", null, "Wind", null, listOf(verse7), null, null, NoteStatus.PRIVATE, null, "2026-10-01T00:00:00Z")
        load(refreshed)

        viewModel.onAction(Action.DeleteSavedNote(otherNote))

        assertEquals(listOf("n2"), deletedIds)
        assertTrue(assertNotNull(state.noteDraft).savedNotes.isEmpty())
    }

    @Test
    fun `deleting a note that is no longer listed deletes nothing`() {
        select(verse7)
        viewModel.onAction(Action.StartNote)

        viewModel.onAction(Action.DeleteSavedNote(otherNote))

        assertTrue(deletedIds.isEmpty())
    }

    @Test
    fun `an edit to a note deleted elsewhere drops notes outside that note's passage`() {
        updateNote = { throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 } }
        select(verse1, verse7)
        viewModel.onAction(Action.StartNote)
        load(savedNote, otherNote)
        openSavedNote(savedNote)
        editFields("my text", isPublic = false, hexColor = null)

        viewModel.onAction(Action.SaveNote)

        val recovered = assertNotNull(state.noteDraft)
        assertEquals(listOf(BibleReference(111, "JHN", 3, 1, 2)), recovered.references)
        assertEquals("my text", recovered.content)
        assertTrue(recovered.savedNotes.isEmpty())
    }

    @Test
    fun `notes loaded without an open composer change nothing`() {
        load(savedNote)

        assertNull(state.noteDraft)
    }

    @Test
    fun `the saved note count counts each loaded note touching the selection once`() {
        val spread =
            Note(
                "spread",
                null,
                "",
                null,
                listOf(verse1, verse2, BibleReference(111, "JHN", 3, 4)),
                null,
                null,
                NoteStatus.PRIVATE,
                null,
                null,
            )
        val second = Note("second", null, "", null, listOf(verse2), null, null, NoteStatus.PRIVATE, null, null)

        fun countFor(vararg verses: Int): Int {
            viewModel.onAction(Action.ClearVerseSelection)
            select(*verses.map { BibleReference(111, "JHN", 3, it) }.toTypedArray())
            return state.savedNoteCount
        }
        assertEquals(0, countFor(1))
        load(spread, second)

        assertEquals(1, countFor(1))
        assertEquals(1, countFor(4))
        assertEquals(2, countFor(2))
        assertEquals(1, countFor(1, 4))
        assertEquals(2, countFor(2, 3))
        assertEquals(0, countFor(3))
        assertEquals(0, countFor())
        assertEquals(0, state.copy(selectedVerses = setOf(BibleReference(222, "JHN", 3, 2))).savedNoteCount)
    }

    @Test
    fun `tapping a note indicator opens the list of that verse's saved notes`() {
        load(savedNote, otherNote)

        viewModel.onAction(Action.ShowSavedNotes(verse7))

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, draft.view)
        assertEquals(listOf(verse7), draft.references)
        assertEquals(listOf(otherNote), draft.savedNotes)
        assertEquals("user:a", draft.sessionId)
    }

    @Test
    fun `editing from a note indicator without write access keeps the edit and the list through a cancelled grant`() {
        hasWriteNotes = false
        load(savedNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        assertEquals(NoteView.SAVED_NOTES, assertNotNull(state.noteDraft).view)
        openSavedNote(savedNote)
        editFields("kept", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.SaveNote)

        assertTrue(updates.isEmpty())
        assertNull(state.noteDraft)
        assertTrue(state.shouldStartNoteSignIn)

        viewModel.onAction(Action.NoteSignInCompleted)
        assertTrue(state.showsVerseActionSheet)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        assertNull(state.noteDraft)

        hasWriteNotes = true
        viewModel.onAction(BibleReaderViewModel.Action.WriteNotesPermissionGranted)

        val resumed = assertNotNull(state.noteDraft)
        assertEquals(NoteView.EDIT, resumed.view)
        assertTrue(resumed.isSavedNotesOnly)
        assertEquals("kept", resumed.content)
        viewModel.onAction(Action.SaveNote)
        assertEquals(listOf("n1" to NoteUpdate(content = "kept")), updates)
    }

    @Test
    fun `a note indicator opens the list alone with or without write access`() {
        hasWriteNotes = false
        load(savedNote, otherNote)

        viewModel.onAction(Action.ShowSavedNotes(verse7))

        val listed = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, listed.view)
        assertEquals(listOf(otherNote), listed.savedNotes)
        assertFalse(listed.isSaveAllowed)
        editFields("ignored", isPublic = true, hexColor = "ffec5b")
        viewModel.onAction(Action.SaveNote)
        assertEquals(listed, state.noteDraft)
        assertTrue(createdRequests.isEmpty())

        viewModel.onAction(Action.RequestDismissNote)
        hasWriteNotes = true
        viewModel.onAction(Action.ShowSavedNotes(verse7))

        val writable = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, writable.view)
        assertFalse(writable.isSaveAllowed)
        viewModel.onAction(Action.SaveNote)
        assertTrue(createdRequests.isEmpty())
    }

    @Test
    fun `Save from the selection composes even over a list held for the grant`() {
        hasWriteNotes = false
        load(savedNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        viewModel.onAction(Action.NoteSignInCompleted)

        viewModel.onAction(Action.StartNote)
        hasWriteNotes = true
        viewModel.onAction(BibleReaderViewModel.Action.WriteNotesPermissionGranted)

        assertEquals(NoteView.COMPOSER, assertNotNull(state.noteDraft).view)
    }

    @Test
    fun `a note indicator opens nothing while signed out, without notes, or over an open draft`() {
        viewModel.onAction(Action.ShowSavedNotes(verse7))
        assertNull(state.noteDraft)

        load(otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse2))
        assertNull(state.noteDraft)

        isSignedIn = false
        viewModel.onAction(Action.ShowSavedNotes(verse7))
        assertNull(state.noteDraft)

        isSignedIn = true
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.ShowSavedNotes(verse7))
        assertEquals(listOf(verse1), assertNotNull(state.noteDraft).references)
    }

    @Test
    fun `a note indicator opens nothing from notes another account loaded`() {
        load(otherNote, sessionId = "user:b")

        viewModel.onAction(Action.ShowSavedNotes(verse7))

        assertNull(state.noteDraft)
    }

    @Test
    fun `notes load for the displayed chapter and a late result for the previous one is ignored`() {
        val john4 = BibleReference(versionId = 111, bookUSFM = "JHN", chapter = 4)
        val john4Verse = BibleReference(111, "JHN", 4, 1)
        val john4Note = Note("n4", null, "Four", null, listOf(john4Verse), null, null, NoteStatus.PRIVATE, null, null)
        val flows =
            mapOf(
                chapter to MutableStateFlow<BibleChapterNotes?>(null),
                john4 to MutableStateFlow<BibleChapterNotes?>(null),
            )
        val requested = mutableListOf<BibleReference>()
        viewModel =
            buildViewModel {
                requested += it
                flows.getValue(it)
            }

        viewModel.onAction(Action.SelectReference(john4))
        flows.getValue(chapter).value = BibleChapterNotes(chapter, "user:a", listOf(otherNote), changeCount = 0)
        flows.getValue(john4).value = BibleChapterNotes(john4, "user:a", listOf(john4Note), changeCount = 0)
        flows.getValue(chapter).value = BibleChapterNotes(chapter, "user:a", listOf(savedNote), changeCount = 0)

        assertEquals(listOf(chapter, john4), requested)
        assertEquals(john4, state.chapterNotes?.chapter)
        assertEquals(listOf(john4Note), state.chapterNotes?.notes(john4Verse))
    }

    private fun editSavedNote() {
        load(savedNote, otherNote)
        select(verse1, verse7)
        viewModel.onAction(Action.StartNote)
        openSavedNote(savedNote)
    }

    @Test
    fun `editing a saved note loads its fields and waits for a change before saving`() {
        editSavedNote()

        val draft = assertNotNull(state.noteDraft)
        assertEquals(savedNote, draft.editingNote)
        assertEquals("Born again", draft.content)
        assertTrue(draft.isPublic)
        assertEquals("FFEC5B", draft.hexColor)
        assertFalse(draft.isSaveAllowed)

        editFields("Born again!", isPublic = true, hexColor = "ffec5b")
        assertTrue(assertNotNull(state.noteDraft).isSaveAllowed)
        editFields("Born again", isPublic = true, hexColor = "ffec5b")
        assertFalse(assertNotNull(state.noteDraft).hasChanges)

        viewModel.onAction(Action.SaveNote)
        assertTrue(updates.isEmpty())
    }

    @Test
    fun `saving an edited note patches only the changed fields of that note`() {
        editSavedNote()
        editFields("Born again", isPublic = false, hexColor = "b4ffc1")

        viewModel.onAction(Action.SaveNote)

        assertEquals(
            listOf("n1" to NoteUpdate(color = NoteUpdate.Field.Value("b4ffc1"), status = NoteStatus.PRIVATE)),
            updates,
        )
        assertTrue(createdRequests.isEmpty())
        assertNull(state.noteDraft)
    }

    @Test
    fun `removing an edited note's color clears it explicitly`() {
        editSavedNote()
        editFields("Born again", isPublic = true, hexColor = null)

        viewModel.onAction(Action.SaveNote)

        assertEquals(listOf("n1" to NoteUpdate(color = NoteUpdate.Field.Clear)), updates)
    }

    @Test
    fun `an edited note cannot save with its text emptied`() {
        editSavedNote()
        editFields("", isPublic = false, hexColor = "FFEC5B")

        viewModel.onAction(Action.SaveNote)

        assertFalse(assertNotNull(state.noteDraft).isSaveAllowed)
        assertTrue(updates.isEmpty())
    }

    @Test
    fun `a failed edit keeps the edited note in the composer for a retry`() {
        updateNote = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR) }
        editSavedNote()
        editFields("Born of the Spirit", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.SaveNote)

        val failed = assertNotNull(state.noteDraft)
        assertTrue(failed.showsSaveError)
        assertEquals(savedNote, failed.editingNote)
        assertEquals("Born of the Spirit", failed.content)

        updateNote = {}
        viewModel.onAction(Action.DismissNoteSaveError)
        viewModel.onAction(Action.SaveNote)
        assertEquals(List(2) { "n1" to NoteUpdate(content = "Born of the Spirit") }, updates)
        assertNull(state.noteDraft)
    }

    @Test
    fun `deleting the note being edited keeps the reader's unsaved text as a new note`() {
        editSavedNote()
        editFields("Born again!", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        assertEquals(listOf("n1"), deletedIds)
        val draft = assertNotNull(state.noteDraft)
        assertEquals(assertNotNull(savedNote.references), draft.references)
        assertEquals(state.noteReferenceTitle(assertNotNull(savedNote.references)), draft.referenceTitle)
        assertTrue(draft.savedNotes.isEmpty())
        assertNull(draft.editingNote)
        assertEquals("Born again!", draft.content)
        assertFalse(draft.isDeleting)
    }

    @Test
    fun `deleting the unchanged edited note empties the composer`() {
        editSavedNote()

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        val draft = assertNotNull(state.noteDraft)
        assertNull(draft.editingNote)
        assertEquals("", draft.content)
        assertFalse(draft.hasChanges)
    }

    @Test
    fun `a failed delete keeps the note listed and shows the error`() {
        deleteNote = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR) }
        editSavedNote()

        viewModel.onAction(Action.DeleteSavedNote(otherNote))

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsSaveError)
        assertEquals(listOf(savedNote, otherNote), draft.savedNotes)
        assertEquals(savedNote, draft.editingNote)
    }

    @Test
    fun `deleting without write access holds the draft through a cancelled grant`() {
        hasWriteNotes = false
        val verse1Note = Note("n2", null, "Wind", null, listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        load(savedNote, verse1Note)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        openSavedNote(savedNote)

        viewModel.onAction(Action.DeleteSavedNote(verse1Note))

        assertTrue(deletedIds.isEmpty())
        assertNull(state.noteDraft)
        assertTrue(state.shouldStartNoteSignIn)

        viewModel.onAction(Action.NoteSignInCompleted)
        hasWriteNotes = true
        viewModel.onAction(BibleReaderViewModel.Action.WriteNotesPermissionGranted)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(savedNote, draft.editingNote)
        viewModel.onAction(Action.DeleteSavedNote(verse1Note))
        assertEquals(listOf("n2"), deletedIds)
    }

    @Test
    fun `deleting the edited note starts a new note under a new request id`() {
        createNote = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR) }
        load(savedNote, otherNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        viewModel.onAction(Action.SaveNote)
        viewModel.onAction(Action.DismissNoteSaveError)
        openSavedNote(savedNote)

        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        createNote = {}
        viewModel.onAction(Action.SaveNote)

        assertEquals(2, createdRequests.size)
        assertTrue(createdRequests[0].requestId != createdRequests[1].requestId)
    }

    @Test
    fun `deleting the edited note after only a color change keeps just that color`() {
        editSavedNote()
        editFields("Born again", isPublic = true, hexColor = "b4ffc1")

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        val draft = assertNotNull(state.noteDraft)
        assertEquals("", draft.content)
        assertFalse(draft.isPublic)
        assertEquals("b4ffc1", draft.hexColor)
    }

    @Test
    fun `saving an edit to a note deleted elsewhere turns the edit into a new note`() {
        val changesBefore = NoteChanges.changeCount.value
        updateNote = { throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 } }
        editSavedNote()
        editFields("Born of the Spirit", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.SaveNote)

        val draft = assertNotNull(state.noteDraft)
        assertTrue(draft.showsSaveError)
        assertNull(draft.editingNote)
        assertTrue(draft.savedNotes.isEmpty())
        assertEquals("Born of the Spirit", draft.content)
        assertEquals(changesBefore + 1, NoteChanges.changeCount.value)

        viewModel.onAction(Action.DismissNoteSaveError)
        viewModel.onAction(Action.SaveNote)
        val created = createdRequests.single()
        assertEquals("Born of the Spirit", created.content)
        assertEquals(savedNote.references, created.references)
        assertNull(state.noteDraft)
    }

    @Test
    fun `a note the server already deleted counts as deleted`() {
        val changesBefore = NoteChanges.changeCount.value
        deleteNote = { throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 } }
        editSavedNote()

        viewModel.onAction(Action.DeleteSavedNote(otherNote))

        val draft = assertNotNull(state.noteDraft)
        assertFalse(draft.showsSaveError)
        assertEquals(listOf(savedNote), draft.savedNotes)
        assertEquals(changesBefore + 1, NoteChanges.changeCount.value)
    }

    private fun editFromList(vararg notes: Note = arrayOf(savedNote, otherNote)) {
        hasWriteNotes = false
        load(*notes)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        hasWriteNotes = true
        openSavedNote(savedNote)
    }

    @Test
    fun `Back from an unchanged edit returns to an empty composer on the selection`() {
        editSavedNote()
        val requestId = assertNotNull(state.noteDraft).requestId

        viewModel.onAction(Action.RequestNoteBack)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, draft.view)
        assertNull(draft.editingNote)
        assertEquals("", draft.content)
        assertFalse(draft.hasChanges)
        assertTrue(draft.requestId != requestId)
        assertEquals(listOf(verse1, verse7), draft.references)
        assertEquals(listOf(savedNote, otherNote), draft.savedNotes)
        assertEquals(setOf(verse1, verse7), state.selectedVerses)
    }

    @Test
    fun `Back from an unchanged edit opened from the list returns to the list`() {
        editFromList()

        viewModel.onAction(Action.RequestNoteBack)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, draft.view)
        assertEquals(listOf(savedNote), draft.savedNotes)
    }

    @Test
    fun `Back from a changed edit asks first and goes back only once the reader discards`() {
        editSavedNote()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.RequestNoteBack)
        assertTrue(assertNotNull(state.noteDraft).showsDiscardConfirmation)
        assertEquals(NoteView.EDIT, assertNotNull(state.noteDraft).view)

        viewModel.onAction(Action.CancelDiscardNote)
        val kept = assertNotNull(state.noteDraft)
        assertFalse(kept.showsDiscardConfirmation)
        assertEquals("Changed", kept.content)

        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.ConfirmDiscardNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, draft.view)
        assertEquals("", draft.content)
        assertFalse(draft.showsDiscardConfirmation)
    }

    @Test
    fun `Back from a changed edit opened from the list returns to the list once discarded`() {
        editFromList()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.ConfirmDiscardNote)

        assertEquals(NoteView.SAVED_NOTES, assertNotNull(state.noteDraft).view)
    }

    @Test
    fun `Close from an edit closes the sheet, asking first when it has changes`() {
        editSavedNote()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.RequestDismissNote)
        assertTrue(assertNotNull(state.noteDraft).showsDiscardConfirmation)
        viewModel.onAction(Action.CancelDiscardNote)
        assertEquals("Changed", assertNotNull(state.noteDraft).content)

        viewModel.onAction(Action.RequestDismissNote)
        viewModel.onAction(Action.ConfirmDiscardNote)

        assertNull(state.noteDraft)
        assertTrue(state.selectedVerses.isEmpty())
    }

    @Test
    fun `Close from an unchanged edit opened from the list closes the sheet`() {
        editFromList()

        viewModel.onAction(Action.RequestDismissNote)

        assertNull(state.noteDraft)
    }

    @Test
    fun `Back does nothing outside an edit`() {
        load(savedNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        val composer = assertNotNull(state.noteDraft)

        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.ConfirmDiscardNote)

        assertEquals(composer, state.noteDraft)
    }

    @Test
    fun `Back and Close do nothing while an edit saves`() {
        val response = CompletableDeferred<Unit>()
        updateNote = { response.await() }
        editSavedNote()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")
        viewModel.onAction(Action.SaveNote)

        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.RequestDismissNote)

        val saving = assertNotNull(state.noteDraft)
        assertTrue(saving.isSaving)
        assertEquals(NoteView.EDIT, saving.view)
        assertFalse(saving.showsDiscardConfirmation)
        response.complete(Unit)
        assertNull(state.noteDraft)
    }

    @Test
    fun `Back and Close do nothing while an unchanged edit deletes`() {
        val response = CompletableDeferred<Unit>()
        deleteNote = { response.await() }
        editSavedNote()
        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.RequestDismissNote)

        val deleting = assertNotNull(state.noteDraft)
        assertTrue(deleting.isDeleting)
        assertEquals(NoteView.EDIT, deleting.view)
        response.complete(Unit)
    }

    @Test
    fun `confirming discard does nothing while a delete is in flight`() {
        val response = CompletableDeferred<Unit>()
        editSavedNote()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")
        viewModel.onAction(Action.RequestDismissNote)
        deleteNote = { response.await() }
        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        viewModel.onAction(Action.ConfirmDiscardNote)

        val deleting = assertNotNull(state.noteDraft)
        assertTrue(deleting.isDeleting)
        assertEquals(NoteView.EDIT, deleting.view)
        response.complete(Unit)
    }

    @Test
    fun `the delete message keeps typed text only when deleting really keeps it`() {
        editSavedNote()
        assertFalse(assertNotNull(state.noteDraft).isTextKeptOnDelete)

        editFields("Born again", isPublic = false, hexColor = null)
        assertFalse(assertNotNull(state.noteDraft).isTextKeptOnDelete)

        editFields("", isPublic = false, hexColor = null)
        assertFalse(assertNotNull(state.noteDraft).isTextKeptOnDelete)

        editFields("Changed", isPublic = false, hexColor = null)
        assertTrue(assertNotNull(state.noteDraft).isTextKeptOnDelete)

        viewModel.onAction(Action.RequestNoteBack)
        viewModel.onAction(Action.ConfirmDiscardNote)
        assertFalse(assertNotNull(state.noteDraft).isTextKeptOnDelete)

        editFields("Typed", isPublic = false, hexColor = null)
        assertTrue(assertNotNull(state.noteDraft).isTextKeptOnDelete)
    }

    @Test
    fun `Delete is offered only while the edited note is still listed`() {
        editSavedNote()
        assertTrue(assertNotNull(state.noteDraft).isEditingNoteDeletable)

        load(otherNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(savedNote, draft.editingNote)
        assertFalse(draft.isEditingNoteDeletable)
    }

    @Test
    fun `a refused refresh while editing removes Delete but keeps the edit and its text`() {
        editSavedNote()
        editFields("Born again!", isPublic = true, hexColor = "FFEC5B")

        load(hasLoadFailed = true)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.EDIT, draft.view)
        assertEquals(savedNote, draft.editingNote)
        assertEquals("Born again!", draft.content)
        assertTrue(draft.savedNotes.isEmpty())
        assertFalse(draft.isEditingNoteDeletable)
    }

    @Test
    fun `deleting an edit opened from the list keeps typed text in the composer`() {
        editFromList()
        editFields("Changed", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, draft.view)
        assertEquals("Changed", draft.content)
    }

    @Test
    fun `deleting an unchanged edit opened from the list returns to the notes left`() {
        val verse1Note = Note("n3", null, "Wind", null, listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        editFromList(savedNote, verse1Note)

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, draft.view)
        assertEquals(listOf(verse1Note), draft.savedNotes)
    }

    @Test
    fun `deleting the last listed note keeps the list open until the notes refresh, then closes it`() {
        deleteNote = { NoteChanges.notifyChanged() }
        editFromList(savedNote)

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        val waiting = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, waiting.view)
        assertTrue(waiting.showsSavedNotesProgress)

        load()

        assertNull(state.noteDraft)
        assertTrue(state.selectedVerses.isEmpty())
    }

    @Test
    fun `a list a refresh empties stays open while a delete is in flight and closes once it lands`() {
        val response = CompletableDeferred<Unit>()
        val verse1Note = Note("n3", null, "Wind", null, listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        hasWriteNotes = false
        load(savedNote, verse1Note)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        hasWriteNotes = true
        deleteNote = { response.await() }
        viewModel.onAction(Action.DeleteSavedNote(verse1Note))

        load()

        val deleting = assertNotNull(state.noteDraft)
        assertTrue(deleting.isDeleting)
        assertTrue(deleting.savedNotes.isEmpty())
        response.complete(Unit)
        assertNull(state.noteDraft)
    }

    @Test
    fun `an emptied list refreshed with notes stays open listing them`() {
        val newNote = Note("n4", null, "New", null, listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        deleteNote = { NoteChanges.notifyChanged() }
        editFromList(savedNote)
        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        load(savedNote, newNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(listOf(newNote), draft.savedNotes)
        assertFalse(draft.showsSavedNotesProgress)
    }

    @Test
    fun `an emptied list shows an error once its refresh fails, and recovers with the next one`() {
        deleteNote = { NoteChanges.notifyChanged() }
        editFromList(savedNote)
        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotesProgress)

        load(savedNote, hasLoadFailed = true)

        val failed = assertNotNull(state.noteDraft)
        assertTrue(failed.showsSavedNotesError)
        assertFalse(failed.showsSavedNotesProgress)

        load(savedNote, changeCount = NoteChanges.changeCount.value - 1, hasLoadFailed = true)
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotesProgress)

        load(savedNote)
        assertNull(state.noteDraft)
    }

    @Test
    fun `an emptied list whose refresh the server refuses stays open with the error until a refresh succeeds`() {
        deleteNote = { NoteChanges.notifyChanged() }
        editFromList(savedNote)
        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        load(hasLoadFailed = true)

        val refused = assertNotNull(state.noteDraft)
        assertTrue(refused.showsSavedNotesError)
        assertTrue(refused.savedNotes.isEmpty())

        load()
        assertNull(state.noteDraft)
    }

    @Test
    fun `a refused refresh clears the notes an open list or composer shows`() {
        load(savedNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))

        load(hasLoadFailed = true)

        val list = assertNotNull(state.noteDraft)
        assertTrue(list.savedNotes.isEmpty())
        assertTrue(list.showsSavedNotesError)

        viewModel.onAction(Action.RequestDismissNote)
        load(savedNote)
        select(verse1)
        viewModel.onAction(Action.StartNote)
        load(hasLoadFailed = true)

        val composer = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, composer.view)
        assertTrue(composer.savedNotes.isEmpty())
    }

    @Test
    fun `a list that fills again after a failed refresh waits, without the old error, while its note is deleted`() {
        val newNote = Note("n4", null, "New", null, listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        deleteNote = { NoteChanges.notifyChanged() }
        editFromList(savedNote)
        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        load(savedNote, hasLoadFailed = true)
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotesError)
        load(newNote)

        deleteNote = { awaitCancellation() }
        viewModel.onAction(Action.DeleteSavedNote(newNote))
        load()

        val deleting = assertNotNull(state.noteDraft)
        assertTrue(deleting.isDeleting)
        assertTrue(deleting.showsSavedNotesProgress)
        assertFalse(deleting.showsSavedNotesError)
    }

    @Test
    fun `an emptied list closes at once when no notes are loaded or they are for another chapter`() {
        editFromList(savedNote)
        loadedNotes.value = null
        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        assertNull(state.noteDraft)

        editFromList(savedNote)
        load(changeCount = -1, chapter = BibleReference(111, "JHN", 4))
        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        assertNull(state.noteDraft)
    }

    @Test
    fun `Back to a list a refresh emptied closes it once the notes are current`() {
        editFromList(savedNote)
        load(changeCount = NoteChanges.changeCount.value - 1)
        assertEquals(NoteView.EDIT, assertNotNull(state.noteDraft).view)

        viewModel.onAction(Action.RequestNoteBack)
        assertTrue(assertNotNull(state.noteDraft).showsSavedNotesProgress)

        load()
        assertNull(state.noteDraft)
    }

    @Test
    fun `an edit from the list to a note deleted elsewhere becomes a new note in the composer`() {
        updateNote = { throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 } }
        editFromList()
        editFields("Born of the Spirit", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.SaveNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, draft.view)
        assertEquals("Born of the Spirit", draft.content)
    }

    @Test
    fun `deleting an edited note with kept text uses that note's passage for the next save`() {
        load(savedNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        openSavedNote(savedNote)
        editFields("Kept text", isPublic = true, hexColor = "FFEC5B")

        viewModel.onAction(Action.DeleteSavedNote(savedNote))

        val passage = assertNotNull(savedNote.references)
        val draft = assertNotNull(state.noteDraft)
        assertEquals(passage, draft.references)
        assertEquals(state.noteReferenceTitle(passage), draft.referenceTitle)
        assertEquals(emptyList(), draft.savedNotes)

        createNote = {}
        viewModel.onAction(Action.SaveNote)
        assertEquals(passage, createdRequests.single().references)
    }

    @Test
    fun `a 404 while saving an empty-text note from the list opens the composer with the error`() {
        val emptyNote =
            Note("n0", null, "", "AACC00", listOf(verse1), null, null, NoteStatus.PRIVATE, null, null)
        hasWriteNotes = false
        load(emptyNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        hasWriteNotes = true
        openSavedNote(emptyNote)
        editFields(content = "", isPublic = false, hexColor = null)

        updateNote = { throw mockk<YouVersionNetworkException> { every { statusCode } returns 404 } }
        viewModel.onAction(Action.SaveNote)

        val draft = assertNotNull(state.noteDraft)
        assertEquals(NoteView.COMPOSER, draft.view)
        assertFalse(draft.isSavedNotesOnly)
        assertTrue(draft.showsSaveError)

        load()
        assertTrue(assertNotNull(state.noteDraft).showsSaveError)
        assertEquals(NoteView.COMPOSER, state.noteDraft?.view)
    }

    @Test
    fun `an emptied list stays open while a delete error is showing until the reader dismisses it`() {
        val settledChangeCount = NoteChanges.changeCount.value + 1
        deleteNote = {
            NoteChanges.notifyChanged()
            throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR)
        }
        editFromList(savedNote)
        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        viewModel.onAction(Action.RequestNoteBack)

        val failed = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, failed.view)
        assertTrue(failed.showsSaveError)

        load(changeCount = settledChangeCount)

        val waiting = assertNotNull(state.noteDraft)
        assertTrue(waiting.showsSavedNotesProgress)
        assertTrue(waiting.showsSaveError)

        load(changeCount = settledChangeCount)
        assertNotNull(state.noteDraft)

        viewModel.onAction(Action.DismissNoteSaveError)
        assertNull(state.noteDraft)
    }

    @Test
    fun `a reader who can write notes edits and deletes saved notes with sign-in disabled`() {
        isSignInEnabled = false
        load(savedNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))

        openSavedNote(savedNote)
        assertEquals(savedNote, assertNotNull(state.noteDraft).editingNote)

        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        assertEquals(listOf("n1"), deletedIds)
    }

    @Test
    fun `a signed-in reader without write access and no sign-in cannot edit or delete saved notes`() {
        isSignInEnabled = false
        hasWriteNotes = false
        load(savedNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))

        val listed = assertNotNull(state.noteDraft)
        assertEquals(NoteView.SAVED_NOTES, listed.view)

        openSavedNote(savedNote)
        assertEquals(NoteView.SAVED_NOTES, assertNotNull(state.noteDraft).view)
        assertNull(state.noteDraft?.editingNote)

        viewModel.onAction(Action.DeleteSavedNote(savedNote))
        assertTrue(deletedIds.isEmpty())
        assertEquals(NoteView.SAVED_NOTES, assertNotNull(state.noteDraft).view)
    }

    @Test
    fun `a signed-in reader without write access can open notes for editing when sign-in is enabled`() {
        hasWriteNotes = false
        load(savedNote, otherNote)
        viewModel.onAction(Action.ShowSavedNotes(verse1))
        openSavedNote(savedNote)

        assertEquals(NoteView.EDIT, assertNotNull(state.noteDraft).view)
    }
}
