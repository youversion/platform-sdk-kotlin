package com.youversion.platform.reader.audio

import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.reader.domain.UserSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderLyricsDrawerTests {
    private val mainDispatcher = UnconfinedTestDispatcher()
    private var textLoadCount = 0

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun drawerTest(
        storage: InMemoryStorage = InMemoryStorage(),
        block: suspend ReaderLyricsFixture.(TestScope) -> Unit,
    ) = runTest(mainDispatcher) {
        val fixture = ReaderLyricsFixture(this, storage)
        fixture.catalog(audioBible("a"))
        fixture.chapter("a", genesis1)
        fixture.chapter("a", genesis2)
        fixture.chapter("a", exodus1)
        fixture.block(this)
    }

    private val ReaderLyricsFixture.savedStableId: String?
        get() = UserSettingsRepository(storage).readerAudioBibleStableId

    private fun storageWithSaved(stableId: String) =
        InMemoryStorage().also {
            UserSettingsRepository(it).readerAudioBibleStableId = stableId
            it.writtenKeys.clear()
        }

    private fun ReaderLyricsFixture.playableCatalog(vararg audioBibles: AudioBible) {
        catalog(*audioBibles)
        audioBibles.forEach { audioBible ->
            listOf(genesis1, genesis2, exodus1).forEach { chapter(audioBible.id, it) }
        }
    }

    private fun ReaderLyricsFixture.drawerViewModel(): ReaderLyricsViewModel =
        viewModel(
            audioMode = BibleReaderAudioMode.Drawer,
            verseTexts = {
                textLoadCount++
                mapOf(1 to "In the beginning")
            },
        )

    private val ReaderLyricsViewModel.verse: Int?
        get() =
            state.value.displayedVerse
                ?.references
                ?.single()
                ?.verseStart

    @Test
    fun `the first press opens an expanded drawer and plays from the start, without loading text`() =
        drawerTest {
            val viewModel = drawerViewModel()

            viewModel.openOn(genesis1)

            val state = viewModel.state.value
            assertTrue(state.isDrawerActive)
            assertTrue(state.isDrawerExpanded)
            assertFalse(state.isDrawerCollapsed)
            assertFalse(state.isLyricsOpen)
            assertEquals(
                listOf(FakeBibleAudioTransport.Play("a", genesis1, 0, true, Thread.currentThread())),
                transport.plays,
            )
            assertEquals(0, textLoadCount)
        }

    @Test
    fun `without a drawer session every drawer property is false, and Lyrics sets none of them`() =
        drawerTest {
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)
            assertFalse(viewModel.state.value.isDrawerActive)
            assertFalse(viewModel.state.value.isLyricsOpen)

            viewModel.onAction(Action.Open)

            val state = viewModel.state.value
            assertTrue(state.isLyricsOpen)
            assertFalse(state.isDrawerActive || state.isDrawerExpanded || state.isDrawerCollapsed)
        }

    @Test
    fun `a press while the lookup is pending or found nothing opens nothing`() =
        drawerTest {
            val held = holdChapter("a", genesis1)
            val viewModel = drawerViewModel()
            viewModel.showInReader(genesis1)

            viewModel.onAction(Action.Open)
            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)

            held.complete(null)
            settle()
            viewModel.onAction(Action.Open)

            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            assertTrue(transport.plays.isEmpty())
        }

    @Test
    fun `while playing, each way to collapse keeps playing and Open brings the drawer back where it is`() =
        drawerTest {
            listOf(Action.ToggleControls, Action.Back, Action.Open).forEach { collapse ->
                val viewModel = drawerViewModel()
                viewModel.openOn(genesis1)
                transport.tick(3_500)
                val playCount = transport.plays.size

                viewModel.onAction(collapse)

                assertTrue(viewModel.state.value.isDrawerCollapsed, "$collapse")
                assertTrue(transport.isAudible, "$collapse")
                transport.tick(4_000)

                viewModel.onAction(Action.Open)

                assertTrue(viewModel.state.value.isDrawerExpanded, "$collapse")
                assertTrue(transport.isAudible, "$collapse")
                assertEquals(4_000, transport.state.value.positionMilliseconds)
                assertEquals(4_000, viewModel.state.value.positionMilliseconds)
                assertEquals(playCount, transport.plays.size)
                viewModel.onAction(Action.Release)
            }
        }

    @Test
    fun `while paused, collapsing and Open leave it paused where it is`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)
            viewModel.onAction(Action.TogglePlayback)

            viewModel.onAction(Action.ToggleControls)
            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertFalse(transport.isAudible)

            viewModel.onAction(Action.Open)

            assertTrue(viewModel.state.value.isDrawerExpanded)
            assertFalse(transport.isAudible)
            assertFalse(viewModel.state.value.showsPause)
            assertEquals(3_500, transport.state.value.positionMilliseconds)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `Back with the drawer collapsed changes nothing`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.Back)

            viewModel.onAction(Action.Back)

            assertTrue(viewModel.state.value.isDrawerCollapsed)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `Release stops playback and ends the session even while collapsed`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.ToggleControls)

            viewModel.onAction(Action.Release)

            assertNull(transport.state.value.activeOwnerId)
            assertFalse(viewModel.state.value.isDrawerActive)
            assertTrue(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `Open in Lyrics does not toggle its controls`() =
        drawerTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.Open)

            assertEquals(Controls.Expanded, viewModel.active.controls)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `the sleep timer pauses the collapsed drawer and keeps its session`() =
        drawerTest { scope ->
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))
            viewModel.onAction(Action.ToggleControls)

            elapsedRealtimeMilliseconds += 5.minutes.inWholeMilliseconds
            scope.advanceTimeBy(5.minutes)
            scope.runCurrent()

            assertFalse(transport.isAudible)
            assertEquals(Sleep.Off, viewModel.active.sleep)
            assertTrue(viewModel.state.value.isDrawerCollapsed)
        }

    @Test
    fun `a chapter step moves the reader and keeps the drawer, collapsed or expanded, without loading text`() =
        drawerTest {
            listOf(true, false).forEach { isCollapsed ->
                val viewModel = drawerViewModel()
                viewModel.openOn(genesis1)
                if (isCollapsed) viewModel.onAction(Action.ToggleControls)

                viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
                assertEquals(listOf(genesis2), requestedChapters)
                assertEquals(isCollapsed, viewModel.state.value.isDrawerCollapsed)
                viewModel.followChapterRequests()

                assertEquals(genesis2, viewModel.active.reference)
                assertEquals(isCollapsed, viewModel.state.value.isDrawerCollapsed)
                assertEquals(!isCollapsed, viewModel.state.value.isDrawerExpanded)
                assertEquals(genesis2, transport.plays.last().reference)
                assertTrue(transport.isAudible)
                assertEquals(0, textLoadCount)
                viewModel.onAction(Action.Release)
            }
        }

    @Test
    fun `the end of a chapter plays the next one with the drawer still collapsed`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.ToggleControls)

            transport.complete()
            assertEquals(listOf(genesis2), requestedChapters)
            viewModel.followChapterRequests()

            assertEquals(genesis2, viewModel.active.reference)
            assertEquals(genesis2, viewModel.active.recording?.reference)
            assertEquals(listOf(genesis1, genesis2), transport.plays.map { it.reference })
            assertTrue(viewModel.state.value.isDrawerCollapsed)
        }

    @Test
    fun `another chapter or version in the reader keeps the drawer and plays the new recording`() =
        drawerTest {
            val otherVersion = BibleReference(VERSION_ID + 1, "GEN", 1)
            catalog(audioBible("c", versionId = otherVersion.versionId), versionId = otherVersion.versionId)
            chapter("c", otherVersion)
            listOf(true, false).forEach { isPlaying ->
                listOf(genesis2 to "a", otherVersion to "c").forEach { (destination, recordingId) ->
                    val viewModel = drawerViewModel()
                    viewModel.openOn(genesis1)
                    if (!isPlaying) viewModel.onAction(Action.TogglePlayback)
                    val controls = viewModel.active.controls

                    viewModel.showInReader(destination)

                    assertTrue(viewModel.state.value.isDrawerActive)
                    assertEquals(controls, viewModel.active.controls)
                    assertEquals(destination, viewModel.active.reference)
                    assertEquals(recordingId, viewModel.active.recording?.id)
                    assertEquals(isPlaying, transport.isAudible)
                    assertEquals(isPlaying, viewModel.state.value.showsPause)
                    viewModel.onAction(Action.Release)
                }
            }
        }

    @Test
    fun `a chapter the reader opens without audio closes the drawer and hides Play`() =
        drawerTest {
            noChapter("a", genesis2)
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)

            viewModel.showInReader(genesis2)

            assertFalse(viewModel.state.value.isDrawerActive)
            assertFalse(transport.isAudible)
            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            assertEquals(PlayButtonState.Hidden, viewModel.state.value.playButtonState)
        }

    @Test
    fun `a book intro in the reader closes the drawer and hides Play`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)

            viewModel.showInReader(null)

            assertFalse(viewModel.state.value.isDrawerActive)
            assertFalse(transport.isAudible)
            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            assertEquals(PlayButtonState.Hidden, viewModel.state.value.playButtonState)
        }

    @Test
    fun `while the reader looks up a new chapter the drawer stays and Play is disabled`() =
        drawerTest {
            val held = holdChapter("a", genesis2)
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)

            viewModel.showInReader(genesis2)

            assertTrue(viewModel.state.value.isDrawerActive)
            assertEquals(PlayButtonState.Disabled, viewModel.state.value.playButtonState)
            assertFalse(transport.isAudible)

            held.complete(audioChapter("a", genesis2))
            settle()
            assertEquals(genesis2, viewModel.active.reference)
            assertTrue(transport.isAudible)
            assertEquals(PlayButtonState.Enabled, viewModel.state.value.playButtonState)
        }

    @Test
    fun `a range the recording only partly covers opens no drawer`() =
        drawerTest {
            val viewModel = drawerViewModel()

            viewModel.openOn(genesis1Verses1To3)

            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            assertTrue(transport.plays.isEmpty())
        }

    @Test
    fun `a late answer for a chapter already left starts nothing`() =
        drawerTest {
            val heldGenesis2 = holdChapter("a", genesis2)
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            val heldGenesis1 = holdChapter("a", genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            viewModel.onAction(Action.Open)
            assertTrue(viewModel.state.value.isDrawerExpanded)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = false))
            viewModel.followChapterRequests()

            heldGenesis2.complete(audioChapter("a", genesis2))
            settle()
            assertEquals(listOf(genesis1), transport.plays.map { it.reference })

            heldGenesis1.complete(audioChapter("a", genesis1))
            settle()
            assertEquals(listOf(genesis1, genesis1), transport.plays.map { it.reference })
            assertTrue(transport.seeks.isEmpty())
        }

    @Test
    fun `a failed lookup expands a collapsed drawer, where Play retries it`() =
        drawerTest {
            val held = holdChapter("a", genesis2)
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.ToggleControls)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            assertTrue(viewModel.state.value.isDrawerCollapsed)

            held.completeExceptionally(IllegalStateException("offline"))
            settle()

            assertTrue(viewModel.state.value.isAudioLookupFailed)
            assertTrue(viewModel.state.value.isDrawerExpanded)
            chapter("a", genesis2)
            viewModel.onAction(Action.TogglePlayback)
            settle()
            assertFalse(viewModel.state.value.isAudioLookupFailed)
            assertEquals(genesis2, transport.plays.last().reference)
        }

    @Test
    fun `collapsing a drawer whose lookup failed ends its session`() =
        drawerTest {
            listOf(Action.ToggleControls, Action.Back).forEach { collapse ->
                val held = holdChapter("a", genesis2)
                val viewModel = drawerViewModel()
                viewModel.openOn(genesis1)
                viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
                viewModel.followChapterRequests()
                held.completeExceptionally(IllegalStateException("offline"))
                settle()

                viewModel.onAction(collapse)

                assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            }
        }

    @Test
    fun `a step back to verse 1 seeks to its cue, not to the chapter's start, and counts as a seek`() =
        drawerTest {
            chapter(
                "a",
                genesis1,
                listOf(AudioBibleTiming("GEN.1.1", 640, 3_000), AudioBibleTiming("GEN.1.2", 3_000, 5_000)),
            )
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            assertEquals(0, transport.plays.single().positionMilliseconds)
            transport.tick(3_500)
            assertEquals(2, viewModel.verse)
            assertEquals(0, viewModel.state.value.seekCount)

            viewModel.onAction(Action.GoToVerse(isNext = false))

            assertEquals(listOf(640L), transport.seeks)
            assertEquals(640, viewModel.state.value.positionMilliseconds)
            assertEquals(1, viewModel.verse)
            assertEquals(1, viewModel.state.value.seekCount)
        }

    @Test
    fun `only a seek that happens raises the seek count, and it carries on into the next chapter`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.showInReader(genesis1)
            viewModel.onAction(Action.Seek(0.5f))
            assertEquals(0, viewModel.state.value.seekCount)

            viewModel.onAction(Action.Open)
            viewModel.onAction(Action.GoToVerse(isNext = false))
            transport.tick(3_500)
            viewModel.onAction(Action.TogglePlayback)
            viewModel.onAction(Action.ToggleControls)
            assertEquals(0, viewModel.state.value.seekCount)

            viewModel.onAction(Action.Seek(0.5f))
            assertEquals(1, viewModel.state.value.seekCount)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            assertEquals(1, viewModel.state.value.seekCount)
            viewModel.onAction(Action.GoToVerse(isNext = true))
            assertEquals(2, viewModel.state.value.seekCount)
        }

    private fun ReaderLyricsFixture.suspendedDrawer(): ReaderLyricsViewModel =
        drawerViewModel().also {
            it.openOn(genesis1)
            it.onAction(Action.SetReadAlongSuspended(true))
            assertTrue(it.state.value.isReadAlongSuspended)
        }

    @Test
    fun `suspended Read Along lasts while the chapter plays, until the text follows again`() =
        drawerTest {
            val viewModel = suspendedDrawer()

            transport.tick(3_500)
            viewModel.onAction(Action.TogglePlayback)
            viewModel.onAction(Action.ToggleControls)
            assertTrue(viewModel.state.value.isReadAlongSuspended)

            viewModel.onAction(Action.SetReadAlongSuspended(false))
            assertFalse(viewModel.state.value.isReadAlongSuspended)
        }

    @Test
    fun `a seek or a verse step clears suspended Read Along without the text reporting back`() =
        drawerTest {
            val seeks =
                listOf(
                    1_000L to Action.Seek(0.5f),
                    1_000L to Action.GoToVerse(isNext = true),
                    3_500L to Action.GoToVerse(isNext = false),
                )
            seeks.forEach { (position, seek) ->
                val viewModel = suspendedDrawer()
                transport.tick(position)
                assertTrue(viewModel.state.value.isReadAlongSuspended, "$seek")

                viewModel.onAction(seek)

                assertEquals(1, viewModel.state.value.seekCount, "$seek")
                assertFalse(viewModel.state.value.isReadAlongSuspended, "$seek")
                viewModel.onAction(Action.Release)
            }
        }

    @Test
    fun `moving the session to Lyrics clears suspended Read Along, and it stays clear back in the drawer`() =
        drawerTest {
            val viewModel = suspendedDrawer()

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Lyrics))
            assertTrue(viewModel.state.value.isLyricsOpen)
            assertFalse(viewModel.state.value.isReadAlongSuspended)

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Drawer))
            assertTrue(viewModel.state.value.isDrawerActive)
            assertFalse(viewModel.state.value.isReadAlongSuspended)
        }

    @Test
    fun `another chapter or version clears suspended Read Along`() =
        drawerTest {
            catalog(audioBible("b", versionId = 1), versionId = 1)
            chapter("b", BibleReference(1, "GEN", 1))
            val moves =
                listOf<ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit>(
                    { it.onAction(Action.GoToAdjacentChapter(isNext = true)) },
                    { it.showInReader(genesis2) },
                    { it.showInReader(BibleReference(1, "GEN", 1)) },
                )
            moves.forEachIndexed { index, move ->
                val viewModel = suspendedDrawer()

                move(viewModel)

                assertTrue(viewModel.state.value.isDrawerActive, "$index")
                assertFalse(viewModel.state.value.isReadAlongSuspended, "$index")
                viewModel.onAction(Action.Release)
            }
        }

    @Test
    fun `a jump made while the chapter's audio loads keeps Read Along suspended once it is ready`() =
        drawerTest {
            val held = holdChapter("a", genesis2)
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            viewModel.showInReader(genesis2)
            viewModel.onAction(Action.SetReadAlongSuspended(true))

            held.complete(audioChapter("a", genesis2))
            settle()

            assertIs<Media.Ready>(viewModel.active.media)
            assertTrue(viewModel.state.value.isReadAlongSuspended)
        }

    @Test
    fun `ending the session clears suspended Read Along, and nothing suspends it without a drawer session`() =
        drawerTest {
            val viewModel = suspendedDrawer()

            viewModel.onAction(Action.Release)
            assertFalse(viewModel.state.value.isReadAlongSuspended)

            viewModel.onAction(Action.SetReadAlongSuspended(true))
            assertFalse(viewModel.state.value.isReadAlongSuspended)

            viewModel.onAction(Action.Open)
            assertTrue(viewModel.state.value.isDrawerActive)
            assertFalse(viewModel.state.value.isReadAlongSuspended)

            viewModel.onAction(Action.Release)
            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Lyrics))
            viewModel.onAction(Action.Open)
            viewModel.onAction(Action.SetReadAlongSuspended(true))
            assertTrue(viewModel.state.value.isLyricsOpen)
            assertFalse(viewModel.state.value.isReadAlongSuspended)
        }

    @Test
    fun `changing the mode moves an open session, and loads text only for Lyrics`() =
        drawerTest {
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Drawer))
            assertTrue(viewModel.state.value.isDrawerActive)
            assertEquals(0, textLoadCount)

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Lyrics))
            assertTrue(viewModel.state.value.isLyricsOpen)
            assertEquals(1, textLoadCount)

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Drawer))
            assertTrue(viewModel.state.value.isDrawerActive)
            assertTrue(transport.isAudible)
            assertEquals(3_500, viewModel.state.value.positionMilliseconds)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `a mode changed before Play decides what Play opens`() =
        drawerTest {
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Drawer))
            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            viewModel.onAction(Action.Open)

            assertTrue(viewModel.state.value.isDrawerExpanded)
        }

    @Test
    fun `a failed Lyrics session with collapsed controls expands when it moves to the drawer`() =
        drawerTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.ToggleControls)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            held.completeExceptionally(IllegalStateException("offline"))
            settle()
            assertEquals(Controls.Collapsed, viewModel.active.controls)

            viewModel.onAction(Action.UpdateAudioMode(BibleReaderAudioMode.Drawer))

            assertTrue(viewModel.state.value.isDrawerExpanded)
        }

    @Test
    fun `the drawer plays the saved narrator, and follows the reader with it without saving it again`() =
        drawerTest(storageWithSaved("stable-b")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            noChapter("b", genesis2)
            val viewModel = drawerViewModel()

            viewModel.openOn(genesis1)
            viewModel.showInReader(genesis2)
            viewModel.showInReader(exodus1)

            assertTrue(viewModel.state.value.isDrawerActive)
            assertEquals(
                listOf("b" to genesis1, "a" to genesis2, "b" to exodus1),
                transport.plays.map { it.recordingId to it.reference },
            )
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a narrator selected in the drawer is saved, and plays the chapter the reader moves to`() =
        drawerTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.SelectNarrator("b"))
            viewModel.showInReader(genesis2)

            assertEquals("stable-b", savedStableId)
            assertEquals(listOf("a", "b", "b"), transport.plays.map { it.recordingId })
        }

    @Test
    fun `a drawer narrator without a stable id follows the reader, then yields to the saved one when it drops out`() =
        drawerTest(storageWithSaved("stable-a")) {
            playableCatalog(
                audioBible("c", stableId = "stable-c"),
                audioBible("b"),
                audioBible("a", stableId = "stable-a"),
            )
            noChapter("b", exodus1)
            val viewModel = drawerViewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.SelectNarrator("b"))
            viewModel.showInReader(genesis2)
            viewModel.showInReader(exodus1)

            assertEquals(listOf("a", "b", "b", "a"), transport.plays.map { it.recordingId })
            assertEquals(emptyList(), storage.writtenKeys)
        }
}
