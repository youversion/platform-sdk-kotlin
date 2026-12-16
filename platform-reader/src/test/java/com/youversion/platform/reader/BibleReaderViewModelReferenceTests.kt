package com.youversion.platform.reader

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleReaderViewModelReferenceTests {
    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var bibleVersionRepository: BibleVersionRepository
    private lateinit var bibleReaderRepository: BibleReaderRepository
    private lateinit var viewModel: BibleReaderViewModel

    private val defaultReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )

    private val testBibleVersion =
        BibleVersion(
            id = 1,
            abbreviation = "KJV",
            books =
                listOf(
                    BibleBook(
                        id = "GEN",
                        title = "Genesis",
                        fullTitle = null,
                        abbreviation = null,
                        canon = null,
                        chapters = null,
                    ),
                ),
        )

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        bibleVersionRepository = mockk(relaxed = true)
        bibleReaderRepository = mockk(relaxed = true)

        every { bibleReaderRepository.produceBibleReference(any()) } returns defaultReference

        viewModel =
            BibleReaderViewModel(
                bibleReference = null,
                fontDefinitionProvider = null,
                bibleVersionRepository = bibleVersionRepository,
                bibleReaderRepository = bibleReaderRepository,
                userSettingsRepository = mockk(relaxed = true),
                bibleChapterRepository = mockk(relaxed = true),
                languageRepository = mockk(relaxed = true),
                bibleHighlightsRepository =
                    mockk(relaxed = true) {
                        every { highlights } returns
                            MutableStateFlow(emptyList())
                    },
                copyManager = mockk(relaxed = true),
                shareManager = mockk(relaxed = true),
            )
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
        BibleReaderTheme.selectedColorScheme.value = null
    }

    // ----- SelectReference persistence

    @Test
    fun `SelectReference persists the reference and updates state`() {
        val newReference = BibleReference(versionId = 2, bookUSFM = "EXO", chapter = 3)

        showReference(newReference)

        verify { bibleReaderRepository.lastBibleReference = newReference }
        assertEquals(newReference, viewModel.state.value.bibleReference)
    }

    // ----- SwitchToVersion

    @Test
    fun `SwitchToVersion creates new reference and triggers header selection change`() {
        val newVersion = BibleVersion(id = 99, abbreviation = "NIV")
        coEvery { bibleVersionRepository.version(id = 99) } returns newVersion

        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(99))

        assertEquals(99, viewModel.state.value.bibleReference.versionId)
        assertEquals(
            99,
            viewModel.state.value.bibleVersion
                ?.id,
        )
        assertNull(viewModel.state.value.introBookUSFM)
        assertNull(viewModel.state.value.introPassageId)
        coVerify { bibleVersionRepository.version(id = 99) }
    }

    // ----- Version picker selection

    @Test
    fun `SwitchToVersion loads the full version instead of the picked listing entry`() {
        // The picker's list comes from the versions listing endpoint, which carries no books.
        val listedVersion = BibleVersion(id = 99, abbreviation = "NIV")
        val fullVersion = BibleVersion(id = 99, abbreviation = "NIV", books = testBibleVersion.books)
        coEvery { bibleVersionRepository.version(id = 99) } returns fullVersion

        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(listedVersion.id))

        assertEquals(
            fullVersion.books,
            viewModel.state.value.bibleVersion
                ?.books,
        )
    }

    // ----- SelectIntro

    @Test
    fun `SelectIntro updates intro state and bible reference`() {
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro(bookUSFM = "LEV", passageId = "LEV.INTRO1"))

        val state = viewModel.state.value
        assertEquals("LEV", state.introBookUSFM)
        assertEquals("LEV.INTRO1", state.introPassageId)
        assertEquals("LEV", state.bibleReference.bookUSFM)
        assertEquals(1, state.bibleReference.chapter)
    }

    // ----- SelectReference

    @Test
    fun `SelectReference loads new version when version id changed`() {
        showVersion(testBibleVersion)
        val newVersion = BibleVersion(id = 42, abbreviation = "NIV")
        coEvery { bibleVersionRepository.version(id = 42) } returns newVersion
        val newRef = BibleReference(versionId = 42, bookUSFM = "GEN", chapter = 1)

        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(newRef))

        assertEquals(newVersion, viewModel.state.value.bibleVersion)
        assertEquals(newRef, viewModel.state.value.bibleReference)
    }

    @Test
    fun `SelectReference does not reload version when version id unchanged`() {
        showVersion(testBibleVersion)
        clearMocks(bibleVersionRepository, answers = false)
        val newRef = BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 5)

        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(newRef))

        coVerify(exactly = 0) { bibleVersionRepository.version(id = any()) }
        assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
        assertEquals(newRef, viewModel.state.value.bibleReference)
    }

    @Test
    fun `SelectReference clears intro state`() {
        showVersion(testBibleVersion)
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("GEN", "GEN.INTRO1"))
        assertTrue(viewModel.state.value.isViewingIntro)

        val newRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 5)
        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(newRef))

        assertNull(viewModel.state.value.introBookUSFM)
        assertNull(viewModel.state.value.introPassageId)
        assertFalse(viewModel.state.value.isViewingIntro)
    }

    @Test
    fun `SelectReference clears verse selection`() {
        showVersion(testBibleVersion)
        viewModel.onAction(
            BibleReaderViewModel.Action.OnVerseTap(
                BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
            ),
        )
        assertEquals(1, viewModel.state.value.selectedVerses.size)

        viewModel.onAction(
            BibleReaderViewModel.Action.SelectReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 2)),
        )

        assertEquals(0, viewModel.state.value.selectedVerses.size)
    }

    @Test
    fun `SelectReference cancels a pending version fetch when a newer selection arrives`() {
        showVersion(testBibleVersion)
        val firstVersionDeferred = kotlinx.coroutines.CompletableDeferred<BibleVersion>()
        val firstVersion = BibleVersion(id = 42, abbreviation = "NIV")
        val secondRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 3)
        coEvery { bibleVersionRepository.version(id = 42) } coAnswers { firstVersionDeferred.await() }

        viewModel.onAction(
            BibleReaderViewModel.Action.SelectReference(BibleReference(versionId = 42, bookUSFM = "EXO", chapter = 1)),
        )
        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(secondRef))
        firstVersionDeferred.complete(firstVersion)

        assertEquals(secondRef, viewModel.state.value.bibleReference)
        assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
    }

    private fun showVersion(version: BibleVersion) {
        coEvery { bibleVersionRepository.version(id = version.id) } returns version
        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(version.id))
    }

    private fun showReference(reference: BibleReference) {
        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(reference))
    }
}
