package com.youversion.platform.reader

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleBookIntro
import com.youversion.platform.core.bibles.models.BibleChapter
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleReaderViewModelStateTests {
    private val testDispatcher = UnconfinedTestDispatcher()

    private val bibleVersionRepository = mockk<BibleVersionRepository>(relaxed = true)
    private lateinit var viewModel: BibleReaderViewModel

    private val defaultReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )

    private fun createChapters(count: Int): List<BibleChapter> =
        (1..count).map { BibleChapter(id = "ch$it", passageId = "p$it", title = "Chapter $it", verses = null) }

    private val multiBookVersion =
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
                        canon = "old_testament",
                        chapters = createChapters(50),
                    ),
                    BibleBook(
                        id = "LEV",
                        title = "Leviticus",
                        fullTitle = null,
                        abbreviation = null,
                        canon = "old_testament",
                        chapters = createChapters(27),
                        intro =
                            BibleBookIntro(
                                id = "LEV_INTRO",
                                passageId = "LEV.INTRO1",
                                title = "Introduction to Leviticus",
                            ),
                    ),
                ),
        )

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        val bibleReaderRepository = mockk<BibleReaderRepository>(relaxed = true)
        every { bibleReaderRepository.produceBibleReference(any()) } returns defaultReference

        viewModel =
            BibleReaderViewModel(
                bibleReference = null,
                fontDefinitionProvider = null,
                bibleVersionRepository = bibleVersionRepository,
                bibleReaderRepository = bibleReaderRepository,
                userSettingsRepository =
                    mockk(relaxed = true) {
                        every { readerFontSize } returns null
                    },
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

    // ----- isViewingIntro

    @Test
    fun `isViewingIntro is true when both introBookUSFM and introPassageId are non-null`() {
        assertFalse(viewModel.state.value.isViewingIntro)

        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("GEN", "GEN.INTRO1"))

        assertTrue(viewModel.state.value.isViewingIntro)
    }

    @Test
    fun `audioReference is the chapter shown, and null while a book intro shows`() {
        assertEquals(defaultReference, viewModel.state.value.audioReference)

        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("GEN", "GEN.INTRO1"))

        assertEquals(null, viewModel.state.value.audioReference)

        val chapter2 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 2)
        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(chapter2))

        assertEquals(chapter2, viewModel.state.value.audioReference)
    }

    // ----- bookName

    @Test
    fun `bookName returns book name from version when version exists`() {
        showVersion(multiBookVersion)

        assertEquals("Genesis", viewModel.state.value.bookName)
    }

    @Test
    fun `bookName uses introBookUSFM when viewing intro`() {
        showVersion(multiBookVersion)
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))

        assertEquals("Leviticus", viewModel.state.value.bookName)
    }

    @Test
    fun `bookName returns empty string when version is null`() {
        assertEquals("", viewModel.state.value.bookName)
    }

    // ----- hasBookName

    @Test
    fun `hasBookName is true once the version is known`() {
        assertTrue(BibleReaderViewModel.State(defaultReference, bibleVersion = multiBookVersion).hasBookName)
    }

    @Test
    fun `hasBookName is true for a version with no book list, which names the book by its code`() {
        val versionWithoutBooks = BibleVersion(id = 1, abbreviation = "KJV")

        val state = BibleReaderViewModel.State(defaultReference, bibleVersion = versionWithoutBooks)

        assertEquals("GEN", state.bookName)
        assertTrue(state.hasBookName)
    }

    @Test
    fun `hasBookName is false while the version is unknown`() {
        assertFalse(BibleReaderViewModel.State(defaultReference, bibleVersion = null).hasBookName)
    }

    // ----- isScrollTargetInChapter

    @Test
    fun `isScrollTargetInChapter is true for a verse in the chapter shown`() {
        val genesis15 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 5)

        assertTrue(
            BibleReaderViewModel.State(defaultReference, scrollTargetReference = genesis15).isScrollTargetInChapter,
        )
    }

    @Test
    fun `isScrollTargetInChapter is false for a verse in another chapter`() {
        val genesis21 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 2, verse = 1)

        assertFalse(
            BibleReaderViewModel.State(defaultReference, scrollTargetReference = genesis21).isScrollTargetInChapter,
        )
    }

    @Test
    fun `isScrollTargetInChapter is false with no scroll target`() {
        assertFalse(
            BibleReaderViewModel.State(defaultReference, scrollTargetReference = null).isScrollTargetInChapter,
        )
    }

    // ----- bookAndChapter

    @Test
    fun `bookAndChapter returns book name and chapter number`() {
        showVersion(multiBookVersion)

        assertEquals("Genesis 1", viewModel.state.value.bookAndChapter("Intro"))
    }

    @Test
    fun `bookAndChapter returns book name with the provided intro label when viewing intro`() {
        showVersion(multiBookVersion)
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))

        assertEquals("Leviticus Introducción", viewModel.state.value.bookAndChapter("Introducción"))
    }

    @Test
    fun `bookAndChapter returns empty string when bookName is empty`() {
        assertEquals("", viewModel.state.value.bookAndChapter("Intro"))
    }

    // ----- versionAbbreviation

    @Test
    fun `versionAbbreviation returns localizedAbbreviation when available`() {
        showVersion(BibleVersion(id = 1, abbreviation = "KJV", localizedAbbreviation = "KJV-Local"))

        assertEquals("KJV-Local", viewModel.state.value.versionAbbreviation)
    }

    @Test
    fun `versionAbbreviation falls back to abbreviation`() {
        showVersion(BibleVersion(id = 1, abbreviation = "KJV"))

        assertEquals("KJV", viewModel.state.value.versionAbbreviation)
    }

    @Test
    fun `versionAbbreviation falls back to id when no abbreviation`() {
        showVersion(BibleVersion(id = 42))

        assertEquals("42", viewModel.state.value.versionAbbreviation)
    }

    @Test
    fun `versionAbbreviation returns empty string when version is null`() {
        assertEquals("", viewModel.state.value.versionAbbreviation)
    }

    // ----- fontFamily

    @Test
    fun `fontFamily returns selectedFontDefinition fontFamily`() {
        assertEquals(
            ReaderFontSettings.DEFAULT_FONT_DEFINITION.fontFamily,
            viewModel.state.value.fontFamily,
        )
    }

    @Test
    fun `fontFamily reflects updated selectedFontDefinition`() {
        val monoFont = FontDefinition("Monospace", FontFamily.Monospace)
        viewModel.onAction(BibleReaderViewModel.Action.SetFontDefinition(monoFont))

        assertEquals(FontFamily.Monospace, viewModel.state.value.fontFamily)
    }

    @Test
    fun `a signed-in reader sees highlight colors, and Save only once the notes permission is granted`() {
        val signedIn = BibleReaderViewModel.State(defaultReference, isSignedIn = true, isSignInEnabled = false)

        assertTrue(signedIn.showsHighlightColors)
        assertFalse(signedIn.showsSaveAction)
        assertTrue(signedIn.copy(isWriteNotesGranted = true).showsSaveAction)
    }

    @Test
    fun `a signed-out reader who can sign in sees highlight colors and Save`() {
        val signedOut = BibleReaderViewModel.State(defaultReference, isSignedIn = false, isSignInEnabled = true)

        assertTrue(signedOut.showsHighlightColors)
        assertTrue(signedOut.showsSaveAction)
    }

    @Test
    fun `a signed-out reader who cannot sign in sees neither highlight colors nor Save`() {
        val signedOut =
            BibleReaderViewModel.State(
                defaultReference,
                isSignedIn = false,
                isSignInEnabled = false,
                isWriteNotesGranted = true,
            )

        assertFalse(signedOut.showsHighlightColors)
        assertFalse(signedOut.showsSaveAction)
    }

    @Test
    fun `state follows sign-in, sign-in availability and the notes permission as the configuration changes`() {
        var isUserSignedIn = true
        var isSignInAllowed = false
        var isWriteNotesAllowed = true
        val configChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val accountViewModel =
            BibleReaderViewModel(
                bibleReference = null,
                fontDefinitionProvider = null,
                bibleVersionRepository = bibleVersionRepository,
                bibleReaderRepository =
                    mockk(relaxed = true) {
                        every { produceBibleReference(any()) } returns defaultReference
                    },
                userSettingsRepository = mockk(relaxed = true) { every { readerFontSize } returns null },
                bibleChapterRepository = mockk(relaxed = true),
                languageRepository = mockk(relaxed = true),
                bibleHighlightsRepository =
                    mockk(relaxed = true) { every { highlights } returns MutableStateFlow(emptyList()) },
                copyManager = mockk(relaxed = true),
                shareManager = mockk(relaxed = true),
                isSignedIn = { isUserSignedIn },
                hasWriteNotesPermission = { isWriteNotesAllowed },
                isSignInEnabled = { isSignInAllowed },
                configChanges = configChanges,
            )
        val initial = accountViewModel.state.value
        assertEquals(
            Triple(true, false, true),
            Triple(initial.isSignedIn, initial.isSignInEnabled, initial.isWriteNotesGranted),
        )
        assertTrue(initial.showsSaveAction)

        isWriteNotesAllowed = false
        configChanges.tryEmit(Unit)

        val withoutNotes = accountViewModel.state.value
        assertEquals(
            Triple(true, false, false),
            Triple(withoutNotes.isSignedIn, withoutNotes.isSignInEnabled, withoutNotes.isWriteNotesGranted),
        )
        assertFalse(withoutNotes.showsSaveAction)

        isUserSignedIn = false
        isSignInAllowed = true
        configChanges.tryEmit(Unit)

        val changed = accountViewModel.state.value
        assertEquals(
            Triple(false, true, false),
            Triple(changed.isSignedIn, changed.isSignInEnabled, changed.isWriteNotesGranted),
        )
    }

    private fun showVersion(version: BibleVersion) {
        coEvery { bibleVersionRepository.version(id = version.id) } returns version
        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(version.id))
    }
}
