package com.youversion.platform.ui.views

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.youversion.platform.core.Config
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.highlights.models.BibleHighlight
import com.youversion.platform.core.notes.api.NotesApi
import com.youversion.platform.core.notes.domain.BibleChapterNotes
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteCreateRequest
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.core.notes.models.NoteUpdate
import com.youversion.platform.core.users.model.YouVersionPermissions
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class BibleTextNoteIndicatorsTests {
    @get:Rule
    val composeTestRule = createComposeRule()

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
    private val highlightsRepository = mockk<BibleHighlightsRepository>(relaxed = true)
    private val configState = MutableStateFlow<Config?>(null)

    private fun signIn(
        refreshToken: String = "user:a",
        permissions: Set<String> = setOf(YouVersionPermissions.READ_NOTES, YouVersionPermissions.HIGHLIGHTS),
    ) {
        configState.value =
            Config(
                appKey = "test",
                authCallback = "",
                apiHost = "",
                hostEnv = null,
                installId = null,
                accessToken = "token-$refreshToken",
                refreshToken = refreshToken,
                idToken = null,
                expiryDate = null,
                grantedPermissionValues = permissions,
            )
    }

    @Before
    fun setUp() {
        every { highlightsRepository.highlights } returns highlights
        PlatformKoinGraph.start(listOf(module { single { highlightsRepository } }))
        mockkObject(YouVersionPlatformConfiguration)
        mockkObject(YouVersionApi)
        every { YouVersionPlatformConfiguration.configState } returns configState
        coEvery { YouVersionApi.hasValidToken() } returns true
    }

    @After
    fun tearDown() {
        unmockkObject(YouVersionApi)
        unmockkObject(YouVersionPlatformConfiguration)
        PlatformKoinGraph.stop()
    }

    private fun renderLoaded(notesApi: NotesApi): () -> BibleChapterNotes? {
        var chapterNotes: BibleChapterNotes? = null
        composeTestRule.setContent {
            chapterNotes = rememberBibleChapterNotes(reference = chapter, notesApi = notesApi)
        }
        composeTestRule.waitForIdle()
        return { composeTestRule.waitForIdle().let { chapterNotes } }
    }

    private fun renderIndicators(chapterNotes: BibleChapterNotes?): BibleNoteIndicators {
        var indicators: BibleNoteIndicators? = null
        composeTestRule.setContent {
            indicators = rememberBibleNoteIndicators(chapterNotes = chapterNotes)
        }
        composeTestRule.waitForIdle()
        return assertNotNull(indicators)
    }

    @Test
    fun `marks every verse a range or gapped note covers`() {
        val gapped = note("gapped", BibleReference(111, "JHN", 3, 1, 2), verse(7))
        val indicators = renderIndicators(BibleChapterNotes(chapter, "user:a", listOf(gapped), changeCount = 0))

        assertNotNull(indicators.style(verse(1)))
        assertNotNull(indicators.style(verse(2)))
        assertNull(indicators.style(verse(3)))
        assertEquals("Notes 7", assertNotNull(indicators.style(verse(7))).contentDescription)
    }

    @Test
    fun `marks nothing before the notes load`() {
        assertNull(renderIndicators(null).style(verse(1)))
    }

    @Test
    fun `a highlighted verse gets a different marker color`() {
        val indicators =
            renderIndicators(
                BibleChapterNotes(
                    chapter = chapter,
                    sessionId = "user:a",
                    notes = listOf(note("n", verse(1), verse(2))),
                    highlights = listOf(BibleHighlight(verse(2), "#ffec5b")),
                    changeCount = 0,
                ),
            )

        assertNotEquals(
            assertNotNull(indicators.style(verse(1))).backgroundColor,
            assertNotNull(indicators.style(verse(2))).backgroundColor,
        )
    }

    @Test
    fun `BibleText's notes load for the signed-in session and clear when it signs out`() {
        every { YouVersionApi.currentSessionId } returns "session-a"
        signIn()
        val chapterNotes = renderLoaded(FakeNotesApi { PaginatedResponse(listOf(note("a", verse(1)))) })

        val loaded = assertNotNull(chapterNotes())
        assertEquals("session-a", loaded.sessionId)
        assertEquals(listOf("a"), loaded.notes(verse(1)).map { it.id })

        every { YouVersionApi.currentSessionId } returns null
        configState.value = null
        assertNull(chapterNotes())
    }

    @Test
    fun `BibleText keeps its loaded notes when its lifecycle stops and restarts offline`() {
        every { YouVersionApi.currentSessionId } returns "session-a"
        signIn()
        val lifecycleOwner =
            object : LifecycleOwner {
                val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
                override val lifecycle: Lifecycle = registry
            }
        val api = FakeNotesApi { PaginatedResponse(listOf(note("a", verse(1)))) }
        var chapterNotes: BibleChapterNotes? = null
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                chapterNotes = rememberBibleChapterNotes(reference = chapter, notesApi = api)
            }
        }
        composeTestRule.waitForIdle()
        assertNotNull(chapterNotes)

        api.page = { throw IOException("offline") }
        composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.CREATED }
        composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED }
        composeTestRule.waitForIdle()

        assertEquals(listOf("a"), assertNotNull(chapterNotes).notes(verse(1)).map { it.id })
    }
}
