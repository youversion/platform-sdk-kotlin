package com.youversion.platform.ui.views.card

import app.cash.turbine.test
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.ui.views.audio.BibleAudioClip
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackController
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackPhase
import com.youversion.platform.ui.views.audio.FakeBibleAudioPlayerFactory
import com.youversion.platform.ui.views.audio.audioBible
import com.youversion.platform.ui.views.audio.audioBiblePage
import com.youversion.platform.ui.views.audio.audioChapter
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BibleCardViewModelTests {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var bibleVersionRepository: BibleVersionRepository
    private lateinit var audioBiblesApi: AudioBiblesApi

    private val defaultReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )

    private val testBibleVersion = BibleVersion(id = 1, abbreviation = "KJV")
    private val genesis1v1 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
    private val genesis1v2 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2)
    private val genesis1v1Clip = BibleAudioClip("https://example.test/kjv.mp3", "mp3", 0, 3_000)
    private val genesis1v2Clip = BibleAudioClip("https://example.test/kjv.mp3", "mp3", 3_000, 6_000)

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        bibleVersionRepository = mockk(relaxed = true)
        audioBiblesApi = mockk()
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        bibleVersion: BibleVersion? = null,
        reference: BibleReference = defaultReference,
        playbackController: BibleAudioPlaybackController =
            BibleAudioPlaybackController(FakeBibleAudioPlayerFactory()),
    ): BibleCardViewModel =
        BibleCardViewModel(
            reference = reference,
            bibleVersion = bibleVersion,
            bibleVersionRepository = bibleVersionRepository,
            audioBiblesApi = audioBiblesApi,
            playbackController = playbackController,
        )

    // region Initial State

    @Test
    fun `initial state has provided version and copyright hidden`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
            assertFalse(viewModel.state.value.isShowingCopyright)
        }

    @Test
    fun `initial state has null version when none provided`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = null)

            assertNull(viewModel.state.value.bibleVersion)
            assertFalse(viewModel.state.value.isShowingCopyright)
        }

    // endregion

    // region Version Loading

    @Test
    fun `loads version from repository when initialized with null version`() =
        runTest {
            coEvery { bibleVersionRepository.version(id = 1) } returns testBibleVersion

            val viewModel = createViewModel(bibleVersion = null)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
        }

    @Test
    fun `does not load version from repository when initialized with version`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 0) { bibleVersionRepository.version(id = any()) }
            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
        }

    @Test
    fun `emits error event when version loading fails`() =
        runTest {
            coEvery { bibleVersionRepository.version(id = any()) } throws RuntimeException("Network error")

            val viewModel = createViewModel(bibleVersion = null)

            viewModel.events.test {
                testDispatcher.scheduler.advanceUntilIdle()
                assertEquals(BibleCardViewModel.Event.OnErrorLoadingBibleVersion, awaitItem())
            }
            assertNull(viewModel.state.value.bibleVersion)
        }

    @Test
    fun `switching to the shown version loads it after the first lookup failed`() =
        runTest {
            coEvery { bibleVersionRepository.version(id = 1) } throws RuntimeException("offline")
            val viewModel = createViewModel(bibleVersion = null, reference = genesis1v1)
            testDispatcher.scheduler.advanceUntilIdle()
            assertNull(viewModel.state.value.bibleVersion)

            coEvery { bibleVersionRepository.version(id = 1) } returns testBibleVersion
            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(1))
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
        }

    // endregion

    // region Actions

    @Test
    fun `OnViewCopyright sets isShowingCopyright to true`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            viewModel.onAction(BibleCardViewModel.Action.OnViewCopyright)

            assertTrue(viewModel.state.value.isShowingCopyright)
        }

    @Test
    fun `copyright toggle sequence shows copyright then returns to hidden`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            viewModel.onAction(BibleCardViewModel.Action.OnViewCopyright)
            assertTrue(viewModel.state.value.isShowingCopyright)

            viewModel.onAction(BibleCardViewModel.Action.OnCloseCopyright)
            assertFalse(viewModel.state.value.isShowingCopyright)
        }

    // endregion

    // region Edge Cases

    @Test
    fun `OnCloseCopyright is idempotent when already hidden`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            viewModel.onAction(BibleCardViewModel.Action.OnCloseCopyright)

            assertFalse(viewModel.state.value.isShowingCopyright)
        }

    @Test
    fun `OnViewCopyright is idempotent when already showing`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            viewModel.onAction(BibleCardViewModel.Action.OnViewCopyright)
            viewModel.onAction(BibleCardViewModel.Action.OnViewCopyright)

            assertTrue(viewModel.state.value.isShowingCopyright)
        }

    @Test
    fun `copyright actions work independently of version loading`() =
        runTest {
            coEvery { bibleVersionRepository.version(id = 1) } returns testBibleVersion

            val viewModel = createViewModel(bibleVersion = null)

            viewModel.onAction(BibleCardViewModel.Action.OnViewCopyright)
            assertTrue(viewModel.state.value.isShowingCopyright)

            testDispatcher.scheduler.advanceUntilIdle()

            assertTrue(viewModel.state.value.isShowingCopyright)
            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
        }

    // endregion

    // region Version Switching

    @Test
    fun `SwitchToVersion fetches version and updates reference and bibleVersion`() =
        runTest {
            val newVersion = BibleVersion(id = 42, abbreviation = "NIV")
            coEvery { bibleVersionRepository.version(id = newVersion.id) } returns newVersion

            val viewModel = createViewModel(bibleVersion = testBibleVersion)
            testDispatcher.scheduler.advanceUntilIdle()

            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(newVersion.id))
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(newVersion.id, viewModel.state.value.reference.versionId)
            assertEquals("GEN", viewModel.state.value.reference.bookUSFM)
            assertEquals(1, viewModel.state.value.reference.chapter)
            assertEquals(newVersion, viewModel.state.value.bibleVersion)
            coVerify(exactly = 1) { bibleVersionRepository.version(id = newVersion.id) }
        }

    // endregion

    // region Audio

    private fun stubKjvAudio(versionId: Int = 1) {
        coEvery { audioBiblesApi.audioBibles(versionId = versionId, pageSize = 99, pageToken = null) } returns
            audioBiblePage(audioBible("kjv", versionId = versionId))
        coEvery { audioBiblesApi.chapter("kjv", "GEN", "1") } returns
            audioChapter(
                url = "https://example.test/kjv.mp3",
                timings = listOf(AudioBibleTiming("GEN.1.1", 200, 3_000), AudioBibleTiming("GEN.1.2", 3_000, 6_000)),
            )
    }

    private fun BibleCardViewModel.enableAudio(selection: AudioBibleSelection? = null) {
        onAction(BibleCardViewModel.Action.SyncAudioConfiguration(isEnabled = true, audioBibleSelection = selection))
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `audio is looked up once it is enabled`() =
        runTest {
            stubKjvAudio()
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            testDispatcher.scheduler.advanceUntilIdle()

            assertNull(viewModel.state.value.availableAudioClip)
            coVerify(exactly = 0) { audioBiblesApi.audioBibles(any(), any(), any(), any()) }

            viewModel.enableAudio()

            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `disabling audio clears the clip`() =
        runTest {
            stubKjvAudio()
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.onAction(
                BibleCardViewModel.Action.SyncAudioConfiguration(isEnabled = false, audioBibleSelection = null),
            )
            testDispatcher.scheduler.advanceUntilIdle()

            assertNull(viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `audio is not looked up for a passage the version does not have`() =
        runTest {
            stubKjvAudio()
            val viewModel =
                createViewModel(
                    bibleVersion = BibleVersion(id = 1, abbreviation = "KJV", books = emptyList()),
                    reference = genesis1v1,
                )

            viewModel.enableAudio()

            assertTrue(viewModel.state.value.isReferenceUnavailable)
            assertNull(viewModel.state.value.availableAudioClip)
            coVerify(exactly = 0) { audioBiblesApi.audioBibles(any(), any(), any(), any()) }
        }

    @Test
    fun `a failed audio lookup leaves the passage without audio`() =
        runTest {
            coEvery { audioBiblesApi.audioBibles(any(), any(), any(), any()) } throws IllegalStateException("offline")
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)

            viewModel.enableAudio()

            assertNull(viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `a lookup that finishes after the host changes passage is ignored`() =
        runTest {
            val firstPage = CompletableDeferred<Unit>()
            stubKjvAudio()
            coEvery { audioBiblesApi.audioBibles(versionId = 1, pageSize = 99, pageToken = null) } coAnswers {
                firstPage.await()
                audioBiblePage(audioBible("kjv", versionId = 1))
            }
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v2, testBibleVersion))
            firstPage.complete(Unit)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(genesis1v2, viewModel.state.value.reference)
            assertEquals(genesis1v2Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `host inputs equal to the last ones are ignored`() =
        runTest {
            val newVersion = BibleVersion(id = 42, abbreviation = "NIV")
            coEvery { bibleVersionRepository.version(id = 42) } returns newVersion
            val viewModel = createViewModel(bibleVersion = testBibleVersion)
            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(42))
            testDispatcher.scheduler.advanceUntilIdle()

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(defaultReference, testBibleVersion))

            assertEquals(42, viewModel.state.value.reference.versionId)
            assertEquals(newVersion, viewModel.state.value.bibleVersion)
        }

    @Test
    fun `changing the passage stops playback before the new clip loads`() =
        runTest {
            stubKjvAudio()
            val playerFactory = FakeBibleAudioPlayerFactory()
            val playbackController = BibleAudioPlaybackController(playerFactory)
            val viewModel =
                createViewModel(
                    bibleVersion = testBibleVersion,
                    reference = genesis1v1,
                    playbackController = playbackController,
                )
            viewModel.enableAudio()
            viewModel.onAction(BibleCardViewModel.Action.ToggleAudio(viewModel.state.value.ownerId))
            playerFactory.latest.listener.onPlaying()

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v2, testBibleVersion))

            assertEquals(BibleAudioPlaybackPhase.Idle, playbackController.state.value.phase)
            assertEquals(genesis1v2, viewModel.state.value.reference)
        }

    @Test
    fun `a version that loads after the clip hides an unavailable passage`() =
        runTest {
            val versionLoad = CompletableDeferred<BibleVersion>()
            val unavailable = BibleVersion(id = 1, abbreviation = "KJV", books = emptyList())
            coEvery { bibleVersionRepository.version(id = 1) } coAnswers { versionLoad.await() }
            stubKjvAudio()
            val playerFactory = FakeBibleAudioPlayerFactory()
            val playbackController = BibleAudioPlaybackController(playerFactory)
            val viewModel =
                createViewModel(
                    bibleVersion = null,
                    reference = genesis1v1,
                    playbackController = playbackController,
                )
            viewModel.enableAudio()
            viewModel.onAction(BibleCardViewModel.Action.ToggleAudio(viewModel.state.value.ownerId))
            playerFactory.latest.listener.onPlaying()

            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)

            versionLoad.complete(unavailable)
            testDispatcher.scheduler.advanceUntilIdle()

            assertFalse(viewModel.state.value.showsAudioButton)
            assertEquals(BibleAudioPlaybackPhase.Idle, playbackController.state.value.phase)
        }

    @Test
    fun `another card's playback progress leaves this card unchanged`() =
        runTest {
            stubKjvAudio()
            val playerFactory = FakeBibleAudioPlayerFactory()
            val playbackController = BibleAudioPlaybackController(playerFactory)
            val playing =
                createViewModel(
                    bibleVersion = testBibleVersion,
                    reference = genesis1v1,
                    playbackController = playbackController,
                )
            val idle =
                createViewModel(
                    bibleVersion = testBibleVersion,
                    reference = genesis1v1,
                    playbackController = playbackController,
                )
            testDispatcher.scheduler.advanceUntilIdle()
            playing.enableAudio()
            playing.onAction(BibleCardViewModel.Action.ToggleAudio(playing.state.value.ownerId))
            playerFactory.latest.listener.onPlaying()
            testDispatcher.scheduler.advanceUntilIdle()
            playerFactory.latest.listener.onPositionChanged(1_500)
            testDispatcher.scheduler.advanceUntilIdle()

            assertNull(idle.state.value.playbackOwnerId)
            assertNull(idle.state.value.playbackProgress)
            assertTrue(playing.state.value.showsPause)
            assertTrue(playing.state.value.audioProgress != null)
        }

    @Test
    fun `a fuller version for the same passage keeps playback`() =
        runTest {
            stubKjvAudio()
            val playerFactory = FakeBibleAudioPlayerFactory()
            val playbackController = BibleAudioPlaybackController(playerFactory)
            val partial = BibleVersion(id = 1, abbreviation = "KJV")
            val full =
                BibleVersion(
                    id = 1,
                    abbreviation = "KJV",
                    title = "King James Version",
                    copyright = "public domain",
                )
            val viewModel =
                createViewModel(
                    bibleVersion = partial,
                    reference = genesis1v1,
                    playbackController = playbackController,
                )
            viewModel.enableAudio()
            viewModel.onAction(BibleCardViewModel.Action.ToggleAudio(viewModel.state.value.ownerId))
            playerFactory.latest.listener.onPlaying()

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v1, full))

            assertEquals(BibleAudioPlaybackPhase.Playing, playbackController.state.value.phase)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
            assertEquals(
                "public domain",
                viewModel.state.value.bibleVersion
                    ?.copyright,
            )
        }

    @Test
    fun `a fuller version that makes the passage unavailable stops playback`() =
        runTest {
            stubKjvAudio()
            val playerFactory = FakeBibleAudioPlayerFactory()
            val playbackController = BibleAudioPlaybackController(playerFactory)
            val partial = BibleVersion(id = 1, abbreviation = "KJV")
            val unavailable = BibleVersion(id = 1, abbreviation = "KJV", books = emptyList())
            val viewModel =
                createViewModel(
                    bibleVersion = partial,
                    reference = genesis1v1,
                    playbackController = playbackController,
                )
            viewModel.enableAudio()
            viewModel.onAction(BibleCardViewModel.Action.ToggleAudio(viewModel.state.value.ownerId))
            playerFactory.latest.listener.onPlaying()

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v1, unavailable))

            assertEquals(BibleAudioPlaybackPhase.Idle, playbackController.state.value.phase)
            assertFalse(viewModel.state.value.showsAudioButton)
        }

    @Test
    fun `a metadata refresh for the host version drops the picked version's clip`() =
        runTest {
            stubKjvAudio()
            val pickedClip = BibleAudioClip("https://example.test/niv.mp3", "mp3", 0, 3_000)
            coEvery { audioBiblesApi.audioBibles(versionId = 42, pageSize = 99, pageToken = null) } returns
                audioBiblePage(audioBible("niv", versionId = 42))
            coEvery { audioBiblesApi.chapter("niv", "GEN", "1") } returns
                audioChapter(
                    url = "https://example.test/niv.mp3",
                    timings = listOf(AudioBibleTiming("GEN.1.1", 200, 3_000)),
                )
            val partial = BibleVersion(id = 1, abbreviation = "KJV")
            val full =
                BibleVersion(
                    id = 1,
                    abbreviation = "KJV",
                    title = "King James Version",
                    copyright = "public domain",
                )
            coEvery { bibleVersionRepository.version(id = 42) } returns BibleVersion(id = 42, abbreviation = "NIV")
            val viewModel = createViewModel(bibleVersion = partial, reference = genesis1v1)
            viewModel.enableAudio()
            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(42))
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(pickedClip, viewModel.state.value.availableAudioClip)

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v1, full))
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, viewModel.state.value.reference.versionId)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
            assertEquals(
                "public domain",
                viewModel.state.value.bibleVersion
                    ?.copyright,
            )
        }

    @Test
    fun `a metadata refresh during a version switch looks up audio again`() =
        runTest {
            stubKjvAudio()
            val versionLoad = CompletableDeferred<BibleVersion>()
            coEvery { bibleVersionRepository.version(id = 42) } coAnswers { versionLoad.await() }
            val partial = BibleVersion(id = 1, abbreviation = "KJV")
            val full =
                BibleVersion(
                    id = 1,
                    abbreviation = "KJV",
                    title = "King James Version",
                    copyright = "public domain",
                )
            val viewModel = createViewModel(bibleVersion = partial, reference = genesis1v1)
            viewModel.enableAudio()
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)

            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(42))
            testDispatcher.scheduler.advanceUntilIdle()
            assertNull(viewModel.state.value.availableAudioClip)
            assertEquals(1, viewModel.state.value.reference.versionId)

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v1, full))
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, viewModel.state.value.reference.versionId)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
            assertEquals(
                "public domain",
                viewModel.state.value.bibleVersion
                    ?.copyright,
            )

            versionLoad.complete(BibleVersion(id = 42, abbreviation = "NIV"))
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `a passage that becomes available looks up audio`() =
        runTest {
            stubKjvAudio()
            val missingBook = BibleVersion(id = 1, abbreviation = "KJV", books = emptyList())
            val withBook = BibleVersion(id = 1, abbreviation = "KJV", title = "King James Version")
            val viewModel = createViewModel(bibleVersion = missingBook, reference = genesis1v1)
            viewModel.enableAudio()
            coVerify(exactly = 0) { audioBiblesApi.audioBibles(any(), any(), any(), any()) }

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v1, withBook))
            testDispatcher.scheduler.advanceUntilIdle()

            assertFalse(viewModel.state.value.isReferenceUnavailable)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `a fuller version with the same id replaces the partial one`() =
        runTest {
            val partial = BibleVersion(id = 1, abbreviation = "KJV")
            val full =
                BibleVersion(
                    id = 1,
                    abbreviation = "KJV",
                    title = "King James Version",
                    copyright = "public domain",
                )
            val viewModel = createViewModel(bibleVersion = partial, reference = genesis1v1)

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v1, full))

            assertEquals(
                "public domain",
                viewModel.state.value.bibleVersion
                    ?.copyright,
            )
            assertEquals(full.displayTitle(genesis1v1), viewModel.state.value.headerTitle)
        }

    @Test
    fun `new host inputs replace the passage and keep a version that still matches`() =
        runTest {
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v2, null))
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(genesis1v2, viewModel.state.value.reference)
            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
            coVerify(exactly = 0) { bibleVersionRepository.version(id = any()) }
        }

    @Test
    fun `new host inputs in another version load that version`() =
        runTest {
            val newVersion = BibleVersion(id = 42, abbreviation = "NIV")
            coEvery { bibleVersionRepository.version(id = 42) } returns newVersion
            val viewModel = createViewModel(bibleVersion = testBibleVersion)

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(defaultReference.withVersionId(42), null))
            assertNull(viewModel.state.value.bibleVersion)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(newVersion, viewModel.state.value.bibleVersion)
        }

    @Test
    fun `a version that loads after the host changes version is ignored`() =
        runTest {
            val slowVersion = CompletableDeferred<BibleVersion>()
            val newVersion = BibleVersion(id = 42, abbreviation = "NIV")
            coEvery { bibleVersionRepository.version(id = 1) } coAnswers { slowVersion.await() }
            coEvery { bibleVersionRepository.version(id = 42) } returns newVersion
            val viewModel = createViewModel(bibleVersion = null)
            testDispatcher.scheduler.advanceUntilIdle()

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(defaultReference.withVersionId(42), newVersion))
            slowVersion.complete(testBibleVersion)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(newVersion, viewModel.state.value.bibleVersion)
        }

    @Test
    fun `switching version looks up the new version's audio`() =
        runTest {
            stubKjvAudio()
            stubKjvAudio(versionId = 42)
            val newVersion = BibleVersion(id = 42, abbreviation = "NIV")
            coEvery { bibleVersionRepository.version(id = 42) } returns newVersion
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(42))
            assertNull(viewModel.state.value.availableAudioClip)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(42, viewModel.state.value.reference.versionId)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
            coVerify(exactly = 1) { audioBiblesApi.audioBibles(versionId = 42, pageSize = 99, pageToken = null) }
        }

    @Test
    fun `a failed version switch keeps the passage and finds its audio again`() =
        runTest {
            stubKjvAudio()
            coEvery { bibleVersionRepository.version(id = 42) } throws IllegalStateException("offline")
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.events.test {
                viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(42))
                testDispatcher.scheduler.advanceUntilIdle()
                assertEquals(BibleCardViewModel.Event.OnErrorLoadingBibleVersion, awaitItem())
            }

            assertEquals(1, viewModel.state.value.reference.versionId)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `switching to the version already shown keeps the clip`() =
        runTest {
            stubKjvAudio()
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(1))

            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
            coVerify(exactly = 1) { audioBiblesApi.audioBibles(versionId = 1, pageSize = 99, pageToken = null) }
        }

    @Test
    fun `returning to the shown version drops a switch that has not loaded`() =
        runTest {
            stubKjvAudio()
            val slowVersion = CompletableDeferred<BibleVersion>()
            val otherVersion = BibleVersion(id = 42, abbreviation = "NIV")
            coEvery { bibleVersionRepository.version(id = 42) } coAnswers { slowVersion.await() }
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(42))
            viewModel.onAction(BibleCardViewModel.Action.SwitchToVersion(1))
            slowVersion.complete(otherVersion)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, viewModel.state.value.reference.versionId)
            assertEquals(testBibleVersion, viewModel.state.value.bibleVersion)
            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `enabling audio again keeps the clip already found`() =
        runTest {
            stubKjvAudio()
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio()

            viewModel.onAction(
                BibleCardViewModel.Action.SyncAudioConfiguration(isEnabled = true, audioBibleSelection = null),
            )

            assertEquals(genesis1v1Clip, viewModel.state.value.availableAudioClip)
            coVerify(exactly = 1) { audioBiblesApi.chapter("kjv", "GEN", "1") }
        }

    @Test
    fun `the selection is applied on every lookup`() =
        runTest {
            stubKjvAudio()
            var calls = 0
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)
            viewModel.enableAudio { _, audioBibles ->
                calls++
                audioBibles
            }

            viewModel.onAction(BibleCardViewModel.Action.SyncInputs(genesis1v2, testBibleVersion))
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(2, calls)
            assertEquals(genesis1v2Clip, viewModel.state.value.availableAudioClip)
        }

    @Test
    fun `a selection that returns nothing hides audio`() =
        runTest {
            stubKjvAudio()
            val viewModel = createViewModel(bibleVersion = testBibleVersion, reference = genesis1v1)

            viewModel.enableAudio { _, _ -> emptyList() }

            assertNull(viewModel.state.value.availableAudioClip)
        }

    // endregion
}
