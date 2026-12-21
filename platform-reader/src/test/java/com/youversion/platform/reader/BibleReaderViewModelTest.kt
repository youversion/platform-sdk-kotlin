package com.youversion.platform.reader

import androidx.lifecycle.ViewModelStore
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.CopyManager
import com.youversion.platform.reader.domain.ShareManager
import com.youversion.platform.reader.domain.UserSettingsRepository
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleReaderViewModelTest {
    private lateinit var testDispatcher: TestDispatcher

    private lateinit var bibleVersionRepository: BibleVersionRepository
    private lateinit var bibleReaderRepository: BibleReaderRepository
    private lateinit var userSettingsRepository: UserSettingsRepository
    private lateinit var bibleChapterRepository: BibleChapterRepository
    private lateinit var languageRepository: LanguageRepository
    private lateinit var copyManager: CopyManager
    private lateinit var shareManager: ShareManager
    private lateinit var viewModel: BibleReaderViewModel

    private val defaultReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )

    @BeforeTest
    fun setup() {
        testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)

        bibleVersionRepository = mockk(relaxed = true)
        bibleReaderRepository = mockk(relaxed = true)
        userSettingsRepository = mockk(relaxed = true)
        bibleChapterRepository = mockk(relaxed = true)
        languageRepository = mockk(relaxed = true)
        copyManager = mockk(relaxed = true)
        shareManager = mockk(relaxed = true)

        every { bibleReaderRepository.produceBibleReference(any()) } returns defaultReference

        coEvery { bibleVersionRepository.version(any()) } returns
            BibleVersion(id = 1, abbreviation = "KJV")
        coEvery { languageRepository.loadLanguageNames(any()) } returns Unit

        viewModel =
            BibleReaderViewModel(
                bibleReference = null,
                fontDefinitionProvider = null,
                bibleVersionRepository = bibleVersionRepository,
                bibleReaderRepository = bibleReaderRepository,
                userSettingsRepository = userSettingsRepository,
                bibleChapterRepository = bibleChapterRepository,
                languageRepository = languageRepository,
                bibleHighlightsRepository =
                    mockk(relaxed = true) {
                        every { highlights } returns
                            MutableStateFlow(emptyList())
                    },
                copyManager = copyManager,
                shareManager = shareManager,
            )
    }

    @AfterTest
    fun teardown() {
        val store = ViewModelStore()
        store.put("test", viewModel)
        store.clear()
        testDispatcher.scheduler.advanceUntilIdle()
        BibleReaderTheme.selectedColorScheme.value = null
    }

    // ----- Verse Selection

    @Test
    fun `selecting verse adds it to selectedVerses`() =
        runTest(testDispatcher) {
            val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)

            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))

            assertTrue(
                viewModel.state.value.selectedVerses
                    .contains(verseRef),
            )
        }

    @Test
    fun `selecting verse sets showsVerseActionSheet to true`() =
        runTest(testDispatcher) {
            val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)

            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))

            assertTrue(viewModel.state.value.showsVerseActionSheet)
        }

    @Test
    fun `selecting already selected verse removes it`() =
        runTest(testDispatcher) {
            val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)

            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))
            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))

            assertFalse(
                viewModel.state.value.selectedVerses
                    .contains(verseRef),
            )
        }

    @Test
    fun `deselecting last verse sets showsVerseActionSheet to false`() =
        runTest(testDispatcher) {
            val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)

            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))
            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))

            assertFalse(viewModel.state.value.showsVerseActionSheet)
        }

    @Test
    fun `can select multiple verses`() =
        runTest(testDispatcher) {
            val verse1 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
            val verse2 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2)
            val verse3 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 3)

            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verse1))
            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verse2))
            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verse3))

            assertEquals(3, viewModel.state.value.selectedVerses.size)
            assertTrue(
                viewModel.state.value.selectedVerses
                    .containsAll(setOf(verse1, verse2, verse3)),
            )
        }

    @Test
    fun `ClearVerseSelection action clears all selected verses`() =
        runTest(testDispatcher) {
            val verse1 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
            val verse2 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2)

            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verse1))
            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verse2))
            assertEquals(2, viewModel.state.value.selectedVerses.size)

            viewModel.onAction(BibleReaderViewModel.Action.ClearVerseSelection)

            assertTrue(
                viewModel.state.value.selectedVerses
                    .isEmpty(),
            )
            assertFalse(viewModel.state.value.showsVerseActionSheet)
        }

    // ----- Copy & Share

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

    @Test
    fun `copy action clears verse selection`() =
        runTest(testDispatcher) {
            showVersion(testBibleVersion)

            val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
            viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))

            assertTrue(
                viewModel.state.value.selectedVerses
                    .contains(verseRef),
            )
            assertTrue(viewModel.state.value.showsVerseActionSheet)

            viewModel.onAction(BibleReaderViewModel.Action.CopySelectedVerses)

            assertTrue(
                viewModel.state.value.selectedVerses
                    .isEmpty(),
            )
            assertFalse(viewModel.state.value.showsVerseActionSheet)
        }

    @Test
    fun `copy action copies text to clipboard`() =
        runTest(testDispatcher) {
            mockkObject(BibleVersionRendering)
            coEvery {
                BibleVersionRendering.plainTextOf(any(), any())
            } returns "In the beginning God created the heavens and the earth."

            showVersion(testBibleVersion)

            viewModel.onAction(
                BibleReaderViewModel.Action.OnVerseTap(
                    BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
                ),
            )

            viewModel.onAction(BibleReaderViewModel.Action.CopySelectedVerses)
            testDispatcher.scheduler.advanceUntilIdle()

            verify { copyManager.copyText(label = any(), text = any()) }
            unmockkObject(BibleVersionRendering)
        }

    @Test
    fun `share action clears verse selection`() =
        runTest(testDispatcher) {
            showVersion(testBibleVersion)

            viewModel.onAction(
                BibleReaderViewModel.Action.OnVerseTap(
                    BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
                ),
            )

            viewModel.onAction(BibleReaderViewModel.Action.ShareSelectedVerses)

            assertTrue(
                viewModel.state.value.selectedVerses
                    .isEmpty(),
            )
            assertFalse(viewModel.state.value.showsVerseActionSheet)
        }

    @Test
    fun `share action shares text via ShareManager`() =
        runTest(testDispatcher) {
            showVersion(testBibleVersion)

            viewModel.onAction(
                BibleReaderViewModel.Action.OnVerseTap(
                    BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
                ),
            )

            viewModel.onAction(BibleReaderViewModel.Action.ShareSelectedVerses)

            verify { shareManager.shareText(text = any(), title = any()) }
        }

    private fun showVersion(version: BibleVersion) {
        coEvery { bibleVersionRepository.version(id = version.id) } returns version
        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(version.id))
    }
}
