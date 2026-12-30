package com.youversion.platform.reader.di

import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModelStore
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.domain.Storage
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.audio.Availability
import com.youversion.platform.reader.audio.FakeBibleAudioTransport
import com.youversion.platform.reader.audio.ReaderLyricsPhase
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.audio.ReaderPassage
import com.youversion.platform.reader.audio.ReaderPassageHost
import com.youversion.platform.reader.audio.audioBible
import com.youversion.platform.reader.audio.genesis1
import com.youversion.platform.reader.audio.testVersion
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.CopyManager
import com.youversion.platform.reader.domain.SearchRepository
import com.youversion.platform.reader.domain.ShareManager
import com.youversion.platform.reader.domain.UserSettingsRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.koin.core.Koin
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlatformReaderKoinModuleTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    private val mockContext =
        mockk<Context>(relaxed = true) {
            every { getSystemService(ClipboardManager::class.java) } returns mockk(relaxed = true)
        }

    private val mockStorage =
        mockk<Storage>(relaxed = true) {
            every { getStringOrNull(any()) } returns null
        }

    private val upstreamDependencies =
        module {
            single<Storage> { mockStorage }
            single<BibleVersionRepository> { mockk(relaxed = true) }
            single<BibleChapterRepository> { mockk(relaxed = true) }
            single<LanguageRepository> { mockk(relaxed = true) }
            single<BibleHighlightsRepository> {
                mockk(relaxed = true) {
                    every { highlights } returns
                        MutableStateFlow(emptyList())
                }
            }
            single<Context> { mockContext }
        }

    private lateinit var koin: Koin

    private fun createKoin(): Koin {
        koin =
            koinApplication {
                modules(upstreamDependencies, PlatformReaderKoinModule)
            }.koin
        return koin
    }

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun teardown() {
        if (::koin.isInitialized) koin.close()
        Dispatchers.resetMain()
    }

    // ----- Singleton Bindings

    @Test
    fun `BibleReaderRepository resolves as singleton`() {
        val koin = createKoin()

        val first = koin.get<BibleReaderRepository>()
        val second = koin.get<BibleReaderRepository>()

        assertSame(first, second)
    }

    // ----- Factory Bindings

    @Test
    fun `UserSettingsRepository resolves as factory with new instance each time`() {
        val koin = createKoin()

        val first = koin.get<UserSettingsRepository>()
        val second = koin.get<UserSettingsRepository>()

        assertNotSame(first, second)
    }

    @Test
    fun `CopyManager resolves as factory with new instance each time`() {
        val koin = createKoin()

        val first = koin.get<CopyManager>()
        val second = koin.get<CopyManager>()

        assertNotSame(first, second)
    }

    @Test
    fun `ShareManager resolves as factory with new instance each time`() {
        val koin = createKoin()

        val first = koin.get<ShareManager>()
        val second = koin.get<ShareManager>()

        assertNotSame(first, second)
    }

    @Test
    fun `SearchRepository resolves as factory with new instance each time`() {
        val koin = createKoin()

        val first = koin.get<SearchRepository>()
        val second = koin.get<SearchRepository>()

        assertNotSame(first, second)
    }

    // ----- ViewModel Factory Bindings

    @Test
    fun `BibleReaderViewModel resolves with parameter injection`() {
        val koin = createKoin()
        val reference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1)

        val viewModel = koin.get<BibleReaderViewModel> { parametersOf(reference, null) }

        assertEquals("GEN", viewModel.state.value.bibleReference.bookUSFM)
    }

    @Test
    fun `ReaderLyricsViewModel resolves with the transport and an optional selection`() {
        val koin = createKoin()
        val transport = FakeBibleAudioTransport()
        val selection: AudioBibleSelection = { _, audioBibles -> audioBibles }
        val passageHost = ReaderPassageHost(emptyFlow()) {}

        val withSelection = koin.get<ReaderLyricsViewModel> { parametersOf(transport, selection, passageHost) }
        val withoutSelection = koin.get<ReaderLyricsViewModel> { parametersOf(transport, null, passageHost) }

        assertNotSame(withSelection, withoutSelection)
        assertEquals(ReaderLyricsPhase.Idle(Availability.Checking()), withoutSelection.state.value.phase)
    }

    @Test
    fun `ReaderLyricsViewModel resolves with an audio mode, with and without a selection`() {
        val koin = createKoin()
        val transport = FakeBibleAudioTransport()
        val selection: AudioBibleSelection = { _, audioBibles -> audioBibles }
        val passageHost = ReaderPassageHost(emptyFlow()) {}

        listOf(selection, null).forEach { hostSelection ->
            koin.get<ReaderLyricsViewModel> {
                parametersOf(transport, hostSelection, passageHost, BibleReaderAudioMode.Drawer)
            }
        }
    }

    @Test
    fun `a Koin-resolved Drawer view model opens the drawer, and Lyrics opens Lyrics`() =
        runTest(testDispatcher) {
            val listedBible = audioBible("a")
            val audioBiblesApi =
                mockk<AudioBiblesApi> {
                    coEvery { audioBibles(versionId = any(), pageSize = any(), pageToken = null) } returns
                        PaginatedResponse(data = listOf(listedBible), nextPageToken = null)
                    coEvery { audioBible(any()) } returns listedBible
                    coEvery { chapter(any(), any(), any()) } returns
                        AudioBibleChapter(
                            id = "a",
                            passageId = "GEN.1",
                            durationMilliseconds = 6_000,
                            playbackSources =
                                listOf(
                                    AudioBiblePlaybackSource(
                                        "https://example.test/a.mp3",
                                        "mp3",
                                    ),
                                ),
                            timings = null,
                        )
                }
            koin =
                koinApplication {
                    modules(
                        upstreamDependencies,
                        module { single { audioBiblesApi } },
                        PlatformReaderKoinModule,
                    )
                }.koin
            val passages = MutableStateFlow(ReaderPassage(genesis1, testVersion))
            val passageHost = ReaderPassageHost(passages) {}
            val transport = FakeBibleAudioTransport()

            val drawer =
                koin.get<ReaderLyricsViewModel> {
                    parametersOf(transport, null, passageHost, BibleReaderAudioMode.Drawer)
                }
            waitUntilOpen(drawer)
            drawer.onAction(ReaderLyricsViewModel.Action.Open)
            assertTrue(drawer.state.value.isDrawerActive)
            assertFalse(drawer.state.value.isLyricsOpen)

            val lyricsPassages = MutableStateFlow(ReaderPassage(genesis1, testVersion))
            val lyrics =
                koin.get<ReaderLyricsViewModel> {
                    parametersOf(
                        FakeBibleAudioTransport(),
                        null,
                        ReaderPassageHost(lyricsPassages) {},
                        BibleReaderAudioMode.Lyrics,
                    )
                }
            waitUntilOpen(lyrics)
            lyrics.onAction(ReaderLyricsViewModel.Action.Open)
            waitUntilTextSettled(lyrics)
            assertTrue(lyrics.state.value.isLyricsOpen)
            assertFalse(lyrics.state.value.isDrawerActive)
            drawer.onAction(ReaderLyricsViewModel.Action.Release)
            lyrics.onAction(ReaderLyricsViewModel.Action.Release)
            ViewModelStore().apply {
                put("drawer", drawer)
                put("lyrics", lyrics)
                clear()
            }
        }

    @Test
    fun `BibleReaderViewModel resolves with null parameters`() {
        val koin = createKoin()

        koin.get<BibleReaderViewModel> { parametersOf(null, null) }
    }

    /** Waits until [viewModel] has finished looking up the reader's chapter on the loader's own dispatcher. */
    private fun waitUntilOpen(viewModel: ReaderLyricsViewModel) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!viewModel.state.value.showsOpenButton && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertTrue(viewModel.state.value.showsOpenButton)
    }

    /** Waits until Lyrics has finished loading the chapter text, or that load has failed. */
    private fun waitUntilTextSettled(viewModel: ReaderLyricsViewModel) {
        val deadline = System.currentTimeMillis() + 5_000
        while (
            viewModel.state.value.chapterText == null &&
            !viewModel.state.value.isTextFailed &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(20)
        }
        assertTrue(viewModel.state.value.chapterText != null || viewModel.state.value.isTextFailed)
    }
}
