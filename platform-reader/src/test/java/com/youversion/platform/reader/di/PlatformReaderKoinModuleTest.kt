package com.youversion.platform.reader.di

import android.content.ClipboardManager
import android.content.Context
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
import com.youversion.platform.reader.audio.ReaderPassageHost
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.CopyManager
import com.youversion.platform.reader.domain.SearchRepository
import com.youversion.platform.reader.domain.ShareManager
import com.youversion.platform.reader.domain.UserSettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.core.Koin
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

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
    fun `BibleReaderViewModel resolves with null parameters`() {
        val koin = createKoin()

        koin.get<BibleReaderViewModel> { parametersOf(null, null) }
    }
}
