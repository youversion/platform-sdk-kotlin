package com.youversion.platform.core.notes.domain

import com.youversion.platform.core.Config
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.api.YouVersionNetworkException
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.highlights.models.BibleHighlight
import com.youversion.platform.core.notes.api.NotesApi
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteCreateRequest
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.core.notes.models.NoteUpdate
import com.youversion.platform.core.users.model.YouVersionPermissions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleChapterNotesRepositoryTests {
    private val chapter = BibleReference(111, "JHN", 3)

    private fun verse(number: Int) = BibleReference(111, "JHN", 3, number)

    private fun note(
        id: String,
        vararg references: BibleReference,
    ) = Note(
        id = id,
        title = null,
        content = "",
        color = null,
        references = references.toList().takeIf { it.isNotEmpty() },
        languageTag = null,
        tags = null,
        status = NoteStatus.PRIVATE,
        createdTime = null,
        updatedTime = null,
    )

    private class FakeNotesApi(
        var page: suspend (pageToken: String?) -> PaginatedResponse<Note>,
    ) : NotesApi {
        val requestedTokens = mutableListOf<String?>()

        override suspend fun notes(
            references: List<BibleReference>,
            isAnyVersion: Boolean,
            pageSize: Int?,
            pageToken: String?,
        ): PaginatedResponse<Note> {
            requestedTokens += pageToken
            return page(pageToken)
        }

        override suspend fun notes(
            versionId: Int?,
            pageSize: Int?,
            pageToken: String?,
        ): PaginatedResponse<Note> = error("unused")

        override suspend fun note(id: String): Note = error("unused")

        override suspend fun createNote(request: NoteCreateRequest): Note = error("unused")

        override suspend fun updateNote(
            id: String,
            update: NoteUpdate,
        ): Note = error("unused")

        override suspend fun deleteNote(id: String) = error("unused")
    }

    private val highlights = MutableStateFlow<List<BibleHighlight>>(emptyList())
    private val configState = MutableStateFlow<Config?>(null)
    private val noteChangeCount = MutableStateFlow(0)
    private var sessionId: String? = null
    private val reloadedHighlights = mutableListOf<BibleReference>()

    private fun signIn(
        session: String = "user:a",
        permissions: Set<String> = setOf(YouVersionPermissions.READ_NOTES, YouVersionPermissions.HIGHLIGHTS),
    ) {
        sessionId = session
        configState.value =
            Config(
                appKey = "test",
                authCallback = "",
                apiHost = "",
                hostEnv = null,
                installId = null,
                accessToken = "token-$session",
                refreshToken = session,
                idToken = null,
                expiryDate = null,
                grantedPermissionValues = permissions,
            )
    }

    private fun repository(api: NotesApi) =
        BibleChapterNotesRepository(
            notesApi = api,
            highlights = highlights,
            reloadHighlights = { reloadedHighlights += it },
            configState = configState,
            currentSessionId = { sessionId },
            hasValidToken = { true },
            noteChangeCount = noteChangeCount,
        )

    private fun TestScope.collect(
        api: NotesApi,
        repository: BibleChapterNotesRepository = repository(api),
        reference: BibleReference = verse(16),
    ): () -> BibleChapterNotes? {
        var latest: BibleChapterNotes? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.chapterNotes(reference).collect { latest = it }
        }
        return { latest }
    }

    @Test
    fun `chapterNotes follows every page and keeps each note in the chapter once`() =
        runTest {
            val inChapter = note("a", verse(1))
            val api =
                FakeNotesApi { token ->
                    when (token) {
                        null -> {
                            PaginatedResponse(
                                listOf(inChapter, note("other", BibleReference(111, "JHN", 4, 1))),
                                "p2",
                            )
                        }

                        "p2" -> {
                            PaginatedResponse(emptyList(), "p3")
                        }

                        else -> {
                            PaginatedResponse(listOf(inChapter, note("loose"), note("b", verse(7))))
                        }
                    }
                }

            assertEquals(listOf("a", "b"), api.chapterNotes(chapter).map { it.id })
            assertEquals(listOf(null, "p2", "p3"), api.requestedTokens)
        }

    @Test
    fun `chapterNotes fails rather than loop on a repeated page token`() =
        runTest {
            val api = FakeNotesApi { PaginatedResponse(emptyList(), "same") }

            assertFailsWith<IllegalStateException> { api.chapterNotes(chapter) }
        }

    @Test
    fun `loads the chapter holding the reference for the signed-in session`() =
        runTest {
            signIn()
            val gapped = note("gapped", BibleReference(111, "JHN", 3, 1, 2), verse(7))
            val single = note("single", verse(2))
            val notes = collect(FakeNotesApi { PaginatedResponse(listOf(gapped, single)) })

            val loaded = assertNotNull(notes())
            assertEquals(chapter, loaded.chapter)
            assertEquals("user:a", loaded.sessionId)
            assertEquals(listOf("gapped", "single"), loaded.notes(verse(2)).map { it.id })
            assertEquals(listOf("gapped"), loaded.notes(verse(7)).map { it.id })
            assertTrue(loaded.notes(verse(3)).isEmpty())
        }

    @Test
    fun `lists each note touching a selection once`() {
        val spread = note("spread", verse(1), verse(2), verse(4))
        val second = note("second", verse(2))
        val notes = BibleChapterNotes(chapter, "user:a", listOf(spread, second), changeCount = 0)

        fun savedIds(vararg verses: Int) = notes.notes(verses.map(::verse)).map { it.id }

        assertEquals(listOf("spread"), savedIds(1))
        assertEquals(listOf("spread"), savedIds(4))
        assertEquals(listOf("spread", "second"), savedIds(2))
        assertEquals(listOf("spread"), savedIds(1, 4))
        assertEquals(listOf("spread", "second"), savedIds(2, 3))
        assertTrue(savedIds(3).isEmpty())
        assertTrue(savedIds().isEmpty())
        assertTrue(notes.notes(listOf(BibleReference(222, "JHN", 3, 2))).isEmpty())
    }

    @Test
    fun `keeps the chapter's highlights only with the highlights permission`() =
        runTest {
            highlights.value =
                listOf(BibleHighlight(verse(2), "#ffec5b"), BibleHighlight(BibleReference(111, "JHN", 4, 2), "#ffec5b"))
            signIn()
            val notes = collect(FakeNotesApi { PaginatedResponse(listOf(note("n", verse(1), verse(2)))) })

            assertTrue(assertNotNull(notes()).isHighlighted(verse(2)))
            assertFalse(assertNotNull(notes()).isHighlighted(verse(1)))
            assertFalse(assertNotNull(notes()).isHighlighted(BibleReference(111, "JHN", 4, 2)))

            signIn(permissions = setOf(YouVersionPermissions.READ_NOTES))
            assertFalse(assertNotNull(notes()).isHighlighted(verse(2)))
        }

    @Test
    fun `loads nothing without the read notes permission`() =
        runTest {
            signIn(permissions = setOf(YouVersionPermissions.HIGHLIGHTS))
            val api = FakeNotesApi { PaginatedResponse(listOf(note("n", verse(1)))) }
            val notes = collect(api)

            assertNull(notes())
            assertTrue(api.requestedTokens.isEmpty())
        }

    private fun assertRefused(
        notes: BibleChapterNotes?,
        changeCount: Int = noteChangeCount.value,
    ) {
        val refused = assertNotNull(notes)
        assertEquals(chapter, refused.chapter)
        assertEquals(sessionId, refused.sessionId)
        assertEquals(changeCount, refused.changeCount)
        assertTrue(refused.hasLoadFailed)
        assertTrue(refused.notes(chapter).isEmpty())
    }

    @Test
    fun `a failed refresh keeps the notes and a refused one clears them, marked as failed`() =
        runTest {
            signIn()
            val loadedPage: suspend (String?) -> PaginatedResponse<Note> =
                { PaginatedResponse(listOf(note("n", verse(1)))) }
            val api = FakeNotesApi(loadedPage)
            val notes = collect(api)
            assertEquals(1, assertNotNull(notes()).notes(verse(1)).size)

            api.page = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.SERVER_ERROR) }
            noteChangeCount.value++
            assertEquals(1, assertNotNull(notes()).notes(verse(1)).size)

            api.page = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.NOT_PERMITTED) }
            noteChangeCount.value++
            assertRefused(notes())

            api.page = { throw java.io.IOException("offline") }
            noteChangeCount.value++
            assertRefused(notes())

            api.page = loadedPage
            noteChangeCount.value++
            assertEquals(1, assertNotNull(notes()).notes(verse(1)).size)
            assertFalse(assertNotNull(notes()).hasLoadFailed)

            api.page = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.MISSING_AUTHENTICATION) }
            noteChangeCount.value++
            assertRefused(notes())
        }

    @Test
    fun `a first load the server refuses lists no notes, marked as failed`() =
        runTest {
            signIn()
            noteChangeCount.value = 3
            val refusal = YouVersionNetworkException(YouVersionNetworkException.Reason.NOT_PERMITTED)
            val notes = collect(FakeNotesApi { throw refusal })

            assertRefused(notes(), changeCount = 3)
        }

    @Test
    fun `after a refusal, losing the read permission or signing out still makes the notes null`() =
        runTest {
            signIn()
            val notes =
                collect(
                    FakeNotesApi { throw YouVersionNetworkException(YouVersionNetworkException.Reason.NOT_PERMITTED) },
                )
            assertRefused(notes())

            signIn(permissions = setOf(YouVersionPermissions.HIGHLIGHTS))
            assertNull(notes())

            signIn()
            assertRefused(notes())

            sessionId = null
            configState.value = null
            assertNull(notes())
        }

    @Test
    fun `the notes carry the note change count their latest load reflects, whether it succeeded or failed`() =
        runTest {
            signIn()
            noteChangeCount.value = 4
            val api = FakeNotesApi { PaginatedResponse(listOf(note("n", verse(1)))) }
            val notes = collect(api)
            assertEquals(4, assertNotNull(notes()).changeCount)

            val reload = CompletableDeferred<PaginatedResponse<Note>>()
            api.page = { reload.await() }
            noteChangeCount.value++
            assertEquals(4, assertNotNull(notes()).changeCount)
            reload.complete(PaginatedResponse(emptyList()))
            assertEquals(5, assertNotNull(notes()).changeCount)
            assertFalse(assertNotNull(notes()).hasLoadFailed)

            api.page = { throw java.io.IOException("offline") }
            noteChangeCount.value++
            val failed = assertNotNull(notes())
            assertEquals(6, failed.changeCount)
            assertTrue(failed.hasLoadFailed)
            assertTrue(failed.notes(verse(1)).isEmpty())

            api.page = { PaginatedResponse(emptyList()) }
            noteChangeCount.value++
            assertFalse(assertNotNull(notes()).hasLoadFailed)
        }

    @Test
    fun `a failed load after another account signs in still lists none of the previous account's notes`() =
        runTest {
            signIn("user:a")
            val api = FakeNotesApi { PaginatedResponse(listOf(note("a", verse(1)))) }
            val notes = collect(api)
            assertNotNull(notes())

            api.page = { throw java.io.IOException("offline") }
            signIn("user:b")
            noteChangeCount.value++

            assertNull(notes())
        }

    @Test
    fun `a first load that fails leaves the notes unloaded`() =
        runTest {
            signIn()
            val notes = collect(FakeNotesApi { throw java.io.IOException("offline") })

            assertNull(notes())
        }

    @Test
    fun `returning offline to a chapter shows its last loaded notes until access is refused`() =
        runTest {
            signIn()
            val api = FakeNotesApi { PaginatedResponse(listOf(note("a", verse(1)))) }
            val repository = repository(api)
            assertNotNull(collect(api, repository)())

            api.page = { throw java.io.IOException("offline") }
            assertNull(collect(api, repository, BibleReference(111, "JHN", 4, 1))())

            val returned = assertNotNull(collect(api, repository)())
            assertEquals(listOf("a"), returned.notes(verse(1)).map { it.id })

            api.page = { throw YouVersionNetworkException(YouVersionNetworkException.Reason.NOT_PERMITTED) }
            noteChangeCount.value++
            api.page = { throw java.io.IOException("offline") }
            assertNull(collect(api, repository)())
        }

    @Test
    fun `another account signing in never sees the previous account's notes`() =
        runTest {
            signIn("user:a")
            val api = FakeNotesApi { PaginatedResponse(listOf(note("a", verse(1)))) }
            val notes = collect(api)
            assertEquals("user:a", assertNotNull(notes()).sessionId)

            val accountBNotes = CompletableDeferred<PaginatedResponse<Note>>()
            api.page = { accountBNotes.await() }
            signIn("user:b")
            assertNull(notes())

            accountBNotes.complete(PaginatedResponse(listOf(note("b", verse(5)))))
            val loaded = assertNotNull(notes())
            assertEquals("user:b", loaded.sessionId)
            assertEquals(listOf("b"), loaded.notes(verse(5)).map { it.id })
            assertTrue(loaded.notes(verse(1)).isEmpty())

            sessionId = null
            configState.value = null
            assertNull(notes())
        }

    @Test
    fun `a note change reloads the notes and the chapter's highlights only with the highlights permission`() =
        runTest {
            signIn()
            val api = FakeNotesApi { PaginatedResponse(listOf(note("a", verse(1)))) }
            val notes = collect(api)
            assertTrue(reloadedHighlights.isEmpty())

            api.page = { PaginatedResponse(listOf(note("b", verse(4)))) }
            noteChangeCount.value++

            assertTrue(assertNotNull(notes()).notes(verse(1)).isEmpty())
            assertEquals(1, assertNotNull(notes()).notes(verse(4)).size)
            assertEquals(listOf(chapter), reloadedHighlights)

            signIn(permissions = setOf(YouVersionPermissions.READ_NOTES))
            noteChangeCount.value++
            assertEquals(1, reloadedHighlights.size)
        }
}
