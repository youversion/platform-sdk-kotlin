package com.youversion.platform.reader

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleReaderViewModelNavigationTests {
    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var bibleReaderRepository: BibleReaderRepository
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
                        id = "EXO",
                        title = "Exodus",
                        fullTitle = null,
                        abbreviation = null,
                        canon = "old_testament",
                        chapters = createChapters(40),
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

    // ----- Navigating while another version loads

    /**
     * Chooses version 42 from [start], navigates with [navigate] while it loads, then lets it load even though its
     * request was cancelled.
     *
     * @return Every state that [navigate] and the late version set, collected inline so that none is conflated.
     */
    private fun navigateWhileVersionLoads(
        start: BibleReference,
        navigate: () -> Unit,
    ): List<BibleReaderViewModel.State> {
        showVersion(multiBookVersion)
        showReference(start)
        val lateVersion = CompletableDeferred<BibleVersion>()
        coEvery { bibleVersionRepository.version(id = 42) } coAnswers {
            withContext(NonCancellable) { lateVersion.await() }
        }
        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(42))
        assertTrue(viewModel.state.value.isNavigationPending)
        val states = mutableListOf<BibleReaderViewModel.State>()
        val collection =
            CoroutineScope(Executor(Runnable::run).asCoroutineDispatcher()).launch {
                viewModel.state.drop(1).toList(states)
            }

        navigate()
        lateVersion.complete(BibleVersion(id = 42, abbreviation = "NIV"))
        collection.cancel()
        return states
    }

    /** Whether the reader settled on [reference] in the first version and never reported another passage as settled. */
    private fun assertSettledOn(
        reference: BibleReference,
        states: List<BibleReaderViewModel.State>,
    ) {
        assertEquals(reference, viewModel.state.value.bibleReference)
        assertEquals(multiBookVersion, viewModel.state.value.bibleVersion)
        assertFalse(viewModel.state.value.isNavigationPending)
        val settled = states.filterNot { it.isNavigationPending }.map { it.bibleReference to it.introBookUSFM }
        assertEquals(listOf(reference to viewModel.state.value.introBookUSFM), settled.distinct())
    }

    @Test
    fun `a chapter arrow replaces a version that is still loading`() {
        val genesis5 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 5)
        every { bibleReaderRepository.nextChapter(any(), genesis5) } returns
            BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 6)
        every { bibleReaderRepository.previousChapter(any(), genesis5) } returns
            BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 4)
        listOf(
            BibleReaderViewModel.Action.GoToNextChapter to 6,
            BibleReaderViewModel.Action.GoToPreviousChapter to 4,
        ).forEach { (arrow, chapter) ->
            val states = navigateWhileVersionLoads(genesis5) { viewModel.onAction(arrow) }

            assertSettledOn(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = chapter), states)
        }
    }

    @Test
    fun `a chapter arrow into an intro replaces a version that is still loading`() {
        val exodus40 = BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 40)
        val leviticus1 = BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1)
        every { bibleReaderRepository.nextChapter(any(), exodus40) } returns leviticus1
        listOf(
            BibleReaderViewModel.Action.GoToNextChapter to exodus40,
            BibleReaderViewModel.Action.GoToPreviousChapter to leviticus1,
        ).forEach { (arrow, start) ->
            val states = navigateWhileVersionLoads(start) { viewModel.onAction(arrow) }

            assertSettledOn(start, states)
            assertEquals("LEV.INTRO1", viewModel.state.value.introPassageId)
        }
    }

    @Test
    fun `a chapter arrow out of an intro replaces a version that is still loading`() {
        showVersion(multiBookVersion)
        listOf(
            BibleReaderViewModel.Action.GoToNextChapter to BibleReference(1, "LEV", 1),
            BibleReaderViewModel.Action.GoToPreviousChapter to BibleReference(1, "EXO", 40),
        ).forEach { (arrow, destination) ->
            val lateVersion = CompletableDeferred<BibleVersion>()
            coEvery { bibleVersionRepository.version(id = 42) } coAnswers {
                withContext(NonCancellable) { lateVersion.await() }
            }
            viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))
            viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(42))

            viewModel.onAction(arrow)
            lateVersion.complete(BibleVersion(id = 42, abbreviation = "NIV"))

            assertEquals(destination, viewModel.state.value.bibleReference)
            assertEquals(multiBookVersion, viewModel.state.value.bibleVersion)
            assertFalse(viewModel.state.value.isViewingIntro)
            assertFalse(viewModel.state.value.isNavigationPending)
        }
    }

    @Test
    fun `selecting an intro replaces a version that is still loading`() {
        val states =
            navigateWhileVersionLoads(defaultReference) {
                viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))
            }

        assertSettledOn(BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1), states)
        assertEquals("LEV.INTRO1", viewModel.state.value.introPassageId)
    }

    @Test
    fun `a search result replaces a version that is still loading`() {
        val states =
            navigateWhileVersionLoads(defaultReference) {
                viewModel.onAction(
                    BibleReaderViewModel.Action.GoToSearchResult(BibleReference(1, "EXO", chapter = 3, verse = 2)),
                )
            }

        assertSettledOn(BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 3), states)
    }

    @Test
    fun `a chapter arrow with nowhere to go leaves the version loading`() {
        every { bibleReaderRepository.nextChapter(any(), any()) } returns null
        every { bibleReaderRepository.previousChapter(any(), any()) } returns null
        listOf(
            BibleReaderViewModel.Action.GoToNextChapter,
            BibleReaderViewModel.Action.GoToPreviousChapter,
        ).forEach { arrow ->
            navigateWhileVersionLoads(defaultReference) {
                viewModel.onAction(arrow)
                assertTrue(viewModel.state.value.isNavigationPending)
            }

            assertEquals(42, viewModel.state.value.bibleReference.versionId)
            assertFalse(viewModel.state.value.isNavigationPending)
        }
    }

    @Test
    fun `a version that loads lands with its passage in one state`() {
        val states = navigateWhileVersionLoads(defaultReference) {}

        val landed = states.map { Triple(it.bibleVersion?.id, it.bibleReference.versionId, it.isNavigationPending) }
        assertEquals(listOf(Triple<Int?, Int, Boolean>(42, 42, false)), landed.distinct())
    }

    // ----- Counting navigations that landed

    @Test
    fun `the navigation count grows with each passage that lands, including the one already shown`() {
        showVersion(multiBookVersion)
        val exodus40 = BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 40)
        val leviticus1 = BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1)
        every { bibleReaderRepository.nextChapter(any(), exodus40) } returns leviticus1
        listOf(
            BibleReaderViewModel.Action.SelectReference(exodus40),
            BibleReaderViewModel.Action.SelectReference(exodus40),
            BibleReaderViewModel.Action.GoToSearchResult(BibleReference(1, "EXO", chapter = 40, verse = 2)),
            BibleReaderViewModel.Action.GoToNextChapter,
            BibleReaderViewModel.Action.GoToNextChapter,
            BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"),
            BibleReaderViewModel.Action.SwitchToVersion(1),
        ).forEach { navigation ->
            val count = viewModel.state.value.navigationCount

            viewModel.onAction(navigation)

            assertEquals(count + 1, viewModel.state.value.navigationCount, "$navigation")
        }
    }

    @Test
    fun `the navigation count waits for the version, and a version that fails to load leaves it alone`() {
        showVersion(multiBookVersion)
        val count = viewModel.state.value.navigationCount
        val failing = CompletableDeferred<BibleVersion>()
        coEvery { bibleVersionRepository.version(id = 42) } coAnswers { failing.await() }

        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(42))
        assertEquals(count, viewModel.state.value.navigationCount)
        failing.completeExceptionally(IOException("offline"))

        assertFalse(viewModel.state.value.isNavigationPending)
        assertEquals(count, viewModel.state.value.navigationCount)
    }

    // ----- GoToNextChapter

    @Test
    fun `GoToNextChapter when viewing intro navigates to chapter 1 of intro book`() {
        showVersion(multiBookVersion)
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))

        assertTrue(viewModel.state.value.isViewingIntro)

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertFalse(viewModel.state.value.isViewingIntro)
        assertEquals("LEV", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(1, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToNextChapter increments chapter when next chapter exists in same book`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 5))

        val nextRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 6)
        every { bibleReaderRepository.nextChapter(multiBookVersion, any()) } returns nextRef

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertEquals("GEN", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(6, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToNextChapter when next book has intro sets intro state instead of navigating`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 40))

        val nextRef = BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1)
        every { bibleReaderRepository.nextChapter(multiBookVersion, any()) } returns nextRef

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertTrue(viewModel.state.value.isViewingIntro)
        assertEquals("LEV", viewModel.state.value.introBookUSFM)
        assertEquals("LEV.INTRO1", viewModel.state.value.introPassageId)
        assertEquals("EXO", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(40, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToNextChapter when next book has no intro navigates to next book chapter 1`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 50))

        val nextRef = BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 1)
        every { bibleReaderRepository.nextChapter(multiBookVersion, any()) } returns nextRef

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertFalse(viewModel.state.value.isViewingIntro)
        assertEquals("EXO", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(1, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToNextChapter at end of last book does not navigate`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 27))

        every { bibleReaderRepository.nextChapter(multiBookVersion, any()) } returns null

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertEquals("LEV", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(27, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToNextChapter clears verse selection when navigation succeeds`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 5))

        val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
        viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))
        assertEquals(1, viewModel.state.value.selectedVerses.size)

        val nextRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 6)
        every { bibleReaderRepository.nextChapter(multiBookVersion, any()) } returns nextRef

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertEquals(0, viewModel.state.value.selectedVerses.size)
        assertEquals(6, viewModel.state.value.bibleReference.chapter)
    }

    // ----- GoToPreviousChapter

    @Test
    fun `GoToPreviousChapter when viewing intro navigates to last chapter of previous book`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1))
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))

        assertTrue(viewModel.state.value.isViewingIntro)

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertFalse(viewModel.state.value.isViewingIntro)
        assertEquals("EXO", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(40, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToPreviousChapter when viewing intro of first book does nothing`() {
        val versionWithIntroOnFirst =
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
                            intro =
                                BibleBookIntro(
                                    id = "GEN_INTRO",
                                    passageId = "GEN.INTRO1",
                                    title = "Introduction to Genesis",
                                ),
                        ),
                    ),
            )
        showVersion(versionWithIntroOnFirst)
        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("GEN", "GEN.INTRO1"))
        assertTrue(viewModel.state.value.isViewingIntro)

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertTrue(viewModel.state.value.isViewingIntro)
        assertEquals("GEN", viewModel.state.value.introBookUSFM)
        assertEquals("GEN.INTRO1", viewModel.state.value.introPassageId)
    }

    @Test
    fun `GoToPreviousChapter at chapter 1 when current book has intro sets intro state`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1))

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertTrue(viewModel.state.value.isViewingIntro)
        assertEquals("LEV", viewModel.state.value.introBookUSFM)
        assertEquals("LEV.INTRO1", viewModel.state.value.introPassageId)
    }

    @Test
    fun `GoToPreviousChapter at chapter 1 without intro delegates to previousChapter`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 1))

        val prevRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 50)
        every { bibleReaderRepository.previousChapter(multiBookVersion, any()) } returns prevRef

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertEquals("GEN", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(50, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToPreviousChapter at chapter 1 of first book without intro does not navigate`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1))

        every { bibleReaderRepository.previousChapter(multiBookVersion, any()) } returns null

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertEquals("GEN", viewModel.state.value.bibleReference.bookUSFM)
        assertEquals(1, viewModel.state.value.bibleReference.chapter)
    }

    @Test
    fun `GoToPreviousChapter clears verse selection when navigation succeeds`() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 10))

        val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
        viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))
        assertEquals(1, viewModel.state.value.selectedVerses.size)

        val prevRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 9)
        every { bibleReaderRepository.previousChapter(multiBookVersion, any()) } returns prevRef

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertEquals(0, viewModel.state.value.selectedVerses.size)
        assertEquals(9, viewModel.state.value.bibleReference.chapter)
    }

    // ----- Verse range is dropped

    @Test
    fun `SelectIntro drops the verse range`() {
        showReference(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 3, verseStart = 2, verseEnd = 4))

        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))

        assertEquals(BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1), viewModel.state.value.bibleReference)
    }

    @Test
    fun `SelectIntro keeps the verse selection`() {
        val verseRef = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
        viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(verseRef))

        viewModel.onAction(BibleReaderViewModel.Action.SelectIntro("LEV", "LEV.INTRO1"))

        assertEquals(setOf(verseRef), viewModel.state.value.selectedVerses)
    }

    @Test
    fun `GoToPreviousChapter from intro drops the verse range`() {
        enterLeviticusIntroFromVerseRange()

        viewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter)

        assertEquals(
            BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 40),
            viewModel.state.value.bibleReference,
        )
    }

    @Test
    fun `GoToNextChapter from intro drops the verse range`() {
        enterLeviticusIntroFromVerseRange()

        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)

        assertEquals(BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1), viewModel.state.value.bibleReference)
    }

    private fun enterLeviticusIntroFromVerseRange() {
        showVersion(multiBookVersion)
        showReference(BibleReference(versionId = 1, bookUSFM = "EXO", chapter = 40, verseStart = 2, verseEnd = 4))
        every { bibleReaderRepository.nextChapter(multiBookVersion, any()) } returns
            BibleReference(versionId = 1, bookUSFM = "LEV", chapter = 1)
        viewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter)
        assertTrue(viewModel.state.value.isViewingIntro)
        assertEquals(2, viewModel.state.value.bibleReference.verseStart)
    }

    private fun showVersion(version: BibleVersion) {
        coEvery { bibleVersionRepository.version(id = version.id) } returns version
        viewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(version.id))
    }

    private fun showReference(reference: BibleReference) {
        viewModel.onAction(BibleReaderViewModel.Action.SelectReference(reference))
    }
}
