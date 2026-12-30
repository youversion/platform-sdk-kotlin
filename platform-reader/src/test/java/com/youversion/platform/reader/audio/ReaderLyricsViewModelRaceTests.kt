package com.youversion.platform.reader.audio

import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import io.mockk.coVerify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderLyricsViewModelRaceTests {
    private val mainDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun lyricsTest(block: suspend ReaderLyricsFixture.(TestScope) -> Unit) =
        runTest(mainDispatcher) {
            val fixture = ReaderLyricsFixture(this)
            fixture.catalog(audioBible("a"))
            fixture.chapter("a", genesis1)
            fixture.chapter("a", genesis2)
            fixture.chapter("a", exodus1)
            fixture.block(this)
        }

    private fun ReaderLyricsFixture.passTime(
        scope: TestScope,
        duration: Duration,
    ) {
        elapsedRealtimeMilliseconds += duration.inWholeMilliseconds
        scope.advanceTimeBy(duration)
        scope.runCurrent()
    }

    @Test
    fun `a chapter step does not fetch audio until the reader shows the chapter`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            settle()

            coVerify(exactly = 0) { api.chapter("a", "GEN", "2") }
            assertEquals(listOf(genesis2), requestedChapters)
            viewModel.followChapterRequests()
            coVerify(exactly = 1) { api.chapter("a", "GEN", "2") }
        }

    @Test
    fun `a chapter step does not fetch audio while the reader still reports the chapter as pending`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))

            viewModel.showInReader(genesis2, isNavigationPending = true)

            coVerify(exactly = 0) { api.chapter("a", "GEN", "2") }
            assertEquals(listOf(genesis1), transport.plays.map { it.reference })
            viewModel.showInReader(genesis2)
            coVerify(exactly = 1) { api.chapter("a", "GEN", "2") }
            assertEquals(listOf(genesis1, genesis2), transport.plays.map { it.reference })
        }

    @Test
    fun `a held response for an older chapter does not start or replace the current one, A to B to A`() =
        lyricsTest {
            val heldB = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            val heldA = holdChapter("a", genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = false))
            viewModel.followChapterRequests()
            heldB.complete(audioChapter("a", genesis2))
            settle()

            assertEquals(listOf(genesis1), transport.plays.map { it.reference })
            assertIs<Media.Loading>(viewModel.active.media)
            heldA.complete(audioChapter("a", genesis1))
            settle()
            assertEquals(listOf(genesis1, genesis1), transport.plays.map { it.reference })
            assertEquals(genesis1, viewModel.active.reference)
            assertEquals(genesis1, viewModel.active.recording?.reference)
        }

    @Test
    fun `a reader that reports only the last of quick chapter steps still loads it`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = false))
            val last = requestedChapters.last()
            requestedChapters.clear()
            viewModel.showInReader(last)

            assertEquals(listOf(genesis1, genesis1), transport.plays.map { it.reference })
            assertIs<Media.Ready>(viewModel.active.media)
        }

    @Test
    fun `next next previous before the reader reports stays on the last chapter`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            requestedChapters.clear()

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = false))
            assertEquals(listOf(genesis2, exodus1, genesis2), requestedChapters)

            viewModel.showInReader(exodus1, isNavigationPending = true)
            assertEquals(genesis2, viewModel.active.reference)

            viewModel.showInReader(genesis2)

            assertEquals(genesis2, viewModel.active.reference)
            assertIs<Media.Ready>(viewModel.active.media)
        }

    @Test
    fun `a drawer whose chapter step the reader replaced follows the passage the reader settles on`() =
        lyricsTest {
            listOf(exodus1, genesis1).forEach { settled ->
                val viewModel = viewModel(audioMode = BibleReaderAudioMode.Drawer)
                viewModel.openOn(genesis1)
                viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
                viewModel.showInReader(genesis1, isNavigationPending = true)
                assertEquals(genesis2, viewModel.active.reference)

                viewModel.showInReader(settled)

                assertEquals(settled, viewModel.active.reference)
                assertEquals(settled, transport.plays.last().reference)
                assertTrue(transport.isAudible)
                viewModel.onAction(Action.Release)
            }
        }

    @Test
    fun `Lyrics whose chapter step the reader replaced closes on the passage the reader settles on`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))

            viewModel.showInReader(exodus1)

            assertFalse(transport.isAudible)
            assertTrue(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `quick chapter steps settle on the last chapter asked for`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals(exodus1, viewModel.active.reference)
            assertEquals(listOf(genesis1, exodus1), transport.plays.map { it.reference })
        }

    @Test
    fun `another reference in the reader closes Lyrics and stops its audio`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.showInReader(exodus1)

            assertFalse(transport.isAudible)
            assertTrue(viewModel.state.value.showsOpenButton)
            viewModel.onAction(Action.Open)
            assertEquals(exodus1, transport.plays.last().reference)
        }

    @Test
    fun `the sleep deadline survives pause, collapse, and chapter changes`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))
            val armed = viewModel.active.sleep

            passTime(scope, 1.minutes)
            viewModel.onAction(Action.TogglePlayback)
            viewModel.onAction(Action.ToggleControls)
            viewModel.onAction(Action.TogglePlayback)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals(armed, viewModel.active.sleep)
            assertEquals(Sleep.Armed(1, 5.minutes, 300_000), armed)
            passTime(scope, 4.minutes)
            assertEquals(Sleep.Off, viewModel.active.sleep)
            assertFalse(transport.isAudible)
        }

    @Test
    fun `expiry pauses and clears the timer`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))

            passTime(scope, 5.minutes)

            assertEquals(Sleep.Off, viewModel.active.sleep)
            assertFalse(transport.isAudible)
            assertFalse(viewModel.state.value.showsPause)
        }

    @Test
    fun `replacing the timer cancels the old one`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))

            viewModel.onAction(Action.SetSleepTimer(10.minutes))
            passTime(scope, 6.minutes)

            assertTrue(transport.isAudible)
            passTime(scope, 4.minutes)
            assertFalse(transport.isAudible)
        }

    @Test
    fun `turning the timer off cancels it`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))

            viewModel.onAction(Action.SetSleepTimer(null))
            passTime(scope, 6.minutes)

            assertEquals(Sleep.Off, viewModel.active.sleep)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `back cancels the timer`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))
            viewModel.onAction(Action.Back)
            viewModel.onAction(Action.Open)

            passTime(scope, 6.minutes)

            assertTrue(transport.isAudible)
        }

    @Test
    fun `a chapter released after expiry does not start audio`() =
        lyricsTest { scope ->
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            passTime(scope, 5.minutes)
            held.complete(audioChapter("a", genesis2))
            settle()

            assertEquals(1, transport.plays.size)
            assertIs<Media.Ready>(viewModel.active.media)
            assertFalse(viewModel.state.value.showsPause)
        }

    @Test
    fun `a chapter released after the deadline, before the timer runs, does not start audio`() =
        lyricsTest { scope ->
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            elapsedRealtimeMilliseconds = 5.minutes.inWholeMilliseconds
            held.complete(audioChapter("a", genesis2))
            scope.runCurrent()

            assertEquals(1, transport.plays.size)
            assertEquals(Sleep.Off, viewModel.active.sleep)
        }

    @Test
    fun `a failed chapter text load can be tried again`() =
        lyricsTest {
            var attempts = 0
            val viewModel =
                viewModel(
                    verseTexts = {
                        attempts++
                        if (attempts == 1) error("offline") else mapOf(1 to "In the beginning")
                    },
                )

            viewModel.openOn(genesis1)
            assertEquals(null, viewModel.state.value.lyricsText)
            assertTrue(viewModel.state.value.isTextFailed)

            viewModel.onAction(Action.Back)
            viewModel.onAction(Action.Open)

            assertEquals("In the beginning", viewModel.state.value.lyricsText)
        }

    @Test
    fun `play after a paused ending starts again from the beginning of the chapter`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.TogglePlayback)
            transport.tick(4_000)
            viewModel.onAction(Action.Seek(4_000f / 6_000f))

            transport.complete()
            viewModel.onAction(Action.TogglePlayback)

            assertEquals(0, transport.plays.last().positionMilliseconds)
            assertEquals(genesis1, viewModel.active.reference)
            assertTrue(requestedChapters.isEmpty())
            assertTrue(viewModel.state.value.showsPause)
        }

    @Test
    fun `a completion after the timer has paused playback does not play the next chapter`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))

            passTime(scope, 5.minutes)
            transport.complete()
            scope.runCurrent()

            assertEquals(genesis1, viewModel.active.reference)
            assertTrue(requestedChapters.isEmpty())
            assertEquals(1, transport.plays.size)
            assertEquals(Sleep.Off, viewModel.active.sleep)
        }

    @Test
    fun `a completion after the deadline, before the timer runs, does not move on`() =
        lyricsTest { scope ->
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))

            elapsedRealtimeMilliseconds = 5.minutes.inWholeMilliseconds
            transport.complete()
            scope.runCurrent()

            assertTrue(requestedChapters.isEmpty())
            assertEquals(Sleep.Off, viewModel.active.sleep)
        }

    @Test
    fun `a card start is not taken back by a reader load that was already running`() =
        lyricsTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            transport.playCard("card")
            held.complete(audioChapter("a", genesis2))
            settle()

            assertEquals("card", transport.state.value.activeOwnerId)
            assertEquals(1, transport.plays.size)
            assertIs<Media.Ready>(viewModel.active.media)
            assertFalse(viewModel.state.value.showsPause)
        }

    @Test
    fun `card play stops the reader, and the reader leaving does not stop the card`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)

            transport.playCard("card")
            viewModel.onAction(Action.Back)

            assertEquals("card", transport.state.value.activeOwnerId)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `after a card takes the player, Play starts the reader again where it was`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)
            transport.playCard("card")
            assertFalse(viewModel.state.value.showsPause)

            viewModel.onAction(Action.TogglePlayback)

            assertEquals(3_500, transport.plays.last().positionMilliseconds)
            assertNotEquals("card", transport.state.value.activeOwnerId)
            assertTrue(viewModel.state.value.showsPause)
        }

    @Test
    fun `chapter text is indexed off the main thread, once per chapter, and player calls run on it`() =
        lyricsTest { scope ->
            val mainThread = Thread.currentThread()
            val indexThreads = mutableListOf<Thread>()
            val executor = Executors.newSingleThreadExecutor()
            val textDispatcher = executor.asCoroutineDispatcher()
            val textLoaded = CountDownLatch(1)
            val viewModel =
                viewModel(
                    verseTexts = {
                        withContext(textDispatcher) {
                            indexThreads += Thread.currentThread()
                            mapOf(1 to "In the beginning")
                        }
                    },
                )
            viewModel.state
                .onEach { if (it.lyricsText != null) textLoaded.countDown() }
                .launchIn(scope.backgroundScope)

            viewModel.openOn(genesis1)
            assertTrue(textLoaded.await(5, TimeUnit.SECONDS))
            viewModel.onAction(Action.Back)
            viewModel.onAction(Action.Open)
            executor.shutdown()

            assertEquals(1, indexThreads.size)
            assertNotEquals(mainThread, indexThreads.single())
            assertTrue(transport.plays.all { it.thread == mainThread })
        }
}
