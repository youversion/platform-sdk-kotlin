package com.youversion.platform.reader.audio

import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import io.mockk.coEvery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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

private const val STABLE_ID_KEY = "bible-reader-view--audio-bible-stable-id"

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderLyricsViewModelTests {
    private val mainDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun lyricsTest(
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

    private val ReaderLyricsFixture.lastPlay: FakeBibleAudioTransport.Play
        get() = transport.plays.last()

    private val ReaderLyricsFixture.savedStableId: String?
        get() = storage.getStringOrNull(STABLE_ID_KEY)

    private fun storageWithSaved(stableId: String) = InMemoryStorage(mapOf(STABLE_ID_KEY to stableId))

    private fun ReaderLyricsFixture.playableCatalog(vararg audioBibles: AudioBible) {
        catalog(*audioBibles)
        audioBibles.forEach { audioBible ->
            listOf(genesis1, genesis2, exodus1).forEach { chapter(audioBible.id, it) }
        }
    }

    private fun ReaderLyricsFixture.goToNextChapter(viewModel: ReaderLyricsViewModel) {
        viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
        viewModel.followChapterRequests()
    }

    private val ReaderLyricsViewModel.playableRecordingId: String
        get() =
            assertIs<Availability.Playable>(assertIs<ReaderLyricsPhase.Idle>(state.value.phase).availability)
                .recording
                .id

    @Test
    fun `opening a playable chapter shows expanded Lyrics and starts once at offset 0`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)
            assertTrue(viewModel.state.value.showsOpenButton)

            viewModel.onAction(Action.Open)

            assertEquals(Controls.Expanded, viewModel.active.controls)
            assertEquals(
                listOf(FakeBibleAudioTransport.Play("a", genesis1, 0, true, Thread.currentThread())),
                transport.plays,
            )
            assertEquals("In the beginning", viewModel.state.value.lyricsText)
        }

    @Test
    fun `a chapter no recording plays does not offer Lyrics`() =
        lyricsTest {
            noChapter("a", genesis1)
            val viewModel = viewModel()

            viewModel.showInReader(genesis1)

            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            assertFalse(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `a failed audio lookup can be tried again for the same chapter`() =
        lyricsTest {
            var attempts = 0
            coEvery { api.audioBibles(versionId = VERSION_ID, pageSize = 99, pageToken = null) } coAnswers {
                attempts++
                if (attempts == 1) {
                    error("offline")
                } else {
                    PaginatedResponse(data = listOf(audioBible("a")), nextPageToken = null)
                }
            }
            val passageReports = MutableSharedFlow<ReaderPassage>(extraBufferCapacity = 4)
            val viewModel = viewModel(passageHost = ReaderPassageHost(passageReports) { requestedChapters += it })

            passageReports.tryEmit(ReaderPassage(genesis1, testVersion))
            settle()
            assertFalse(viewModel.state.value.showsOpenButton)

            passageReports.tryEmit(ReaderPassage(genesis1, testVersion))
            settle()
            assertTrue(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `a failed chapter request can be tried again for the same chapter`() =
        lyricsTest {
            var attempts = 0
            coEvery { api.chapter("a", "GEN", "1") } coAnswers {
                attempts++
                if (attempts == 1) error("timeout") else audioChapter("a", genesis1)
            }
            val passageReports = MutableSharedFlow<ReaderPassage>(extraBufferCapacity = 4)
            val viewModel = viewModel(passageHost = ReaderPassageHost(passageReports) { requestedChapters += it })

            passageReports.tryEmit(ReaderPassage(genesis1, testVersion))
            settle()
            assertFalse(viewModel.state.value.showsOpenButton)

            passageReports.tryEmit(ReaderPassage(genesis1, testVersion))
            settle()
            assertTrue(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `a failed chapter request during a Lyrics chapter step stays open and Play retries it`() =
        lyricsTest {
            var attempts = 0
            coEvery { api.chapter("a", "GEN", "2") } coAnswers {
                attempts++
                if (attempts == 1) error("timeout") else audioChapter("a", genesis2)
            }
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals(genesis2, viewModel.active.reference)
            assertIs<Media.Failed>(viewModel.active.media)
            assertFalse(viewModel.state.value.showsPause)
            assertTrue(viewModel.state.value.showsErrorText)

            viewModel.onAction(Action.TogglePlayback)
            settle()

            assertIs<Media.Ready>(viewModel.active.media)
            assertTrue(viewModel.state.value.showsPause)
            assertTrue(transport.isAudible)
            assertEquals(genesis2, lastPlay.reference)
        }

    @Test
    fun `switching narrators matches a later verse in a grouped cue when the first verse is untimed`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter(
                "a",
                genesis1,
                timings = listOf(AudioBibleTiming("GEN.1.1+GEN.1.2", 200, 3_000)),
            )
            chapter(
                "b",
                genesis1,
                timings = listOf(AudioBibleTiming("GEN.1.2", 1_500, 4_000)),
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.SelectNarrator("b"))

            assertEquals("b", viewModel.active.recording?.id)
            assertEquals(1_500, lastPlay.positionMilliseconds)
        }

    @Test
    fun `UpdateAudioBibleSelection replaces the selection for subsequent lookups`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter("a", genesis1)
            chapter("b", genesis1)
            chapter("a", genesis2)
            chapter("b", genesis2)
            val viewModel = viewModel(selection = { _, catalog -> catalog.filter { it.id == "a" } })

            viewModel.showInReader(genesis1)
            val initial =
                assertIs<Availability.Playable>(
                    assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase).availability,
                )
            assertEquals("a", initial.recording.id)

            viewModel.onAction(Action.UpdateAudioBibleSelection { _, catalog -> catalog.filter { it.id == "b" } })
            viewModel.showInReader(genesis2)
            val updated =
                assertIs<Availability.Playable>(
                    assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase).availability,
                )
            assertEquals("b", updated.recording.id)
        }

    @Test
    fun `a book intro does not offer Lyrics`() =
        lyricsTest {
            val viewModel = viewModel()

            viewModel.showInReader(null)

            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
        }

    @Test
    fun `a replaced narrator selection is used for the next chapter`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter("b", genesis1)
            chapter("b", genesis2)
            var chosenId = "a"
            val viewModel =
                viewModel(selection = { _, catalog -> catalog.filter { it.id == chosenId } })
            viewModel.openOn(genesis1)
            assertEquals("a", viewModel.active.recording?.id)

            chosenId = "b"
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals("b", viewModel.active.recording?.id)
        }

    @Test
    fun `collapsing keeps the verse, the position, and pause, and expanding keeps the session`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)
            viewModel.onAction(Action.TogglePlayback)

            viewModel.onAction(Action.ToggleControls)

            assertEquals(Controls.Collapsed, viewModel.active.controls)
            assertEquals(
                2,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
            assertFalse(viewModel.state.value.showsPause)
            assertEquals(3_500, viewModel.state.value.positionMilliseconds)

            viewModel.onAction(Action.ToggleControls)

            assertEquals(Controls.Expanded, viewModel.active.controls)
            assertEquals(1, transport.plays.size)
            assertEquals(3_500, transport.state.value.positionMilliseconds)
        }

    @Test
    fun `back returns to reading, stops this session, and clears the timer`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))

            viewModel.onAction(Action.Back)

            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            assertTrue(viewModel.state.value.showsOpenButton)
            assertFalse(transport.isAudible)
            viewModel.onAction(Action.Open)
            assertEquals(Sleep.Off, viewModel.active.sleep)
        }

    @Test
    fun `release stops this session like back`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.Release)

            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            assertFalse(transport.isAudible)
        }

    @Test
    fun `a whole chapter has chapter controls and a sleep timer`() =
        lyricsTest {
            val viewModel = viewModel()

            viewModel.openOn(genesis1)

            assertTrue(viewModel.active.isWholeChapter)
            assertEquals(genesis2, viewModel.active.nextChapter)
            assertTrue(viewModel.active.showsVerseControls)
        }

    @Test
    fun `a range has verse controls and no chapter controls or sleep timer, and a grouped cue steps once`() =
        lyricsTest {
            chapter(
                "a",
                genesis1,
                listOf(
                    AudioBibleTiming("GEN.1.1", 200, 3_000),
                    AudioBibleTiming("GEN.1.2+GEN.1.3", 3_000, 5_000),
                ),
            )
            val viewModel = viewModel()

            viewModel.openOn(genesis1Verses1To3)

            assertFalse(viewModel.active.isWholeChapter)
            assertNull(viewModel.active.nextChapter)
            assertNull(viewModel.active.previousChapter)
            assertTrue(viewModel.active.showsVerseControls)
            viewModel.onAction(Action.SetSleepTimer(5.minutes))
            assertEquals(Sleep.Off, viewModel.active.sleep)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            assertTrue(requestedChapters.isEmpty())

            viewModel.onAction(Action.GoToVerse(isNext = true))

            assertEquals(
                listOf(2, 3),
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.map { it.verseStart },
            )
            assertEquals("Empty", viewModel.state.value.lyricsText)
            viewModel.onAction(Action.GoToVerse(isNext = true))
            assertEquals(3_000, transport.state.value.positionMilliseconds)
        }

    @Test
    fun `next and previous chapters follow the repository across books and skip intros`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis2)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))

            assertEquals(listOf(exodus1), requestedChapters)
            viewModel.followChapterRequests()
            assertEquals(exodus1, viewModel.active.reference)
            assertNull(viewModel.active.nextChapter)
            assertEquals(genesis2, viewModel.active.previousChapter)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))

            assertTrue(requestedChapters.isEmpty())
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = false))
            assertEquals(listOf(genesis2), requestedChapters)
        }

    @Test
    fun `a coverage gap closes Lyrics on that chapter and does not skip ahead`() =
        lyricsTest {
            noChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
            assertFalse(transport.isAudible)
            assertTrue(requestedChapters.isEmpty())
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `a manual chapter change keeps pause and the controls while the chapter loads`() =
        lyricsTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.TogglePlayback)
            viewModel.onAction(Action.ToggleControls)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals(TransportIntent.Paused, (viewModel.active.media as Media.Loading).intent)
            assertEquals(Controls.Collapsed, viewModel.active.controls)
            held.complete(audioChapter("a", genesis2))
            settle()
            assertIs<Media.Ready>(viewModel.active.media)
            assertEquals(1, transport.plays.size)
            assertFalse(viewModel.state.value.showsPause)
        }

    @Test
    fun `a manual chapter change keeps playing`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            assertEquals(FakeBibleAudioTransport.Play("a", genesis2, 0, true, Thread.currentThread()), lastPlay)
            assertTrue(transport.isAudible)
        }

    @Test
    fun `play and pause while a chapter loads sets what happens when it is ready`() =
        lyricsTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()

            viewModel.onAction(Action.TogglePlayback)

            assertFalse(viewModel.state.value.showsPause)
            held.complete(audioChapter("a", genesis2))
            settle()
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `a pause from outside Lyrics does not play the next chapter when the clip ends`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            transport.pauseExternally()
            transport.complete()

            assertEquals(genesis1, viewModel.active.reference)
            assertTrue(requestedChapters.isEmpty())
            viewModel.onAction(Action.TogglePlayback)
            assertEquals(0, lastPlay.positionMilliseconds)
        }

    @Test
    fun `completion of a whole chapter plays the next chapter once, including across a book`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            val genesis1Completion = transport.completion!!

            transport.complete()
            genesis1Completion()

            assertEquals(listOf(genesis2), requestedChapters)
            viewModel.followChapterRequests()
            genesis1Completion()
            assertTrue(requestedChapters.isEmpty())
            transport.complete()
            assertEquals(listOf(exodus1), requestedChapters)
            viewModel.followChapterRequests()
            assertEquals(listOf(genesis1, genesis2, exodus1), transport.plays.map { it.reference })
            assertTrue(transport.isAudible)
        }

    @Test
    fun `the last chapter stays on its text, paused at its end`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(exodus1)

            transport.complete()

            assertTrue(requestedChapters.isEmpty())
            assertEquals(exodus1, viewModel.active.reference)
            assertFalse(viewModel.state.value.showsPause)
            assertEquals(6_000, viewModel.state.value.positionMilliseconds)
            viewModel.onAction(Action.TogglePlayback)
            assertEquals(0, lastPlay.positionMilliseconds)
        }

    @Test
    fun `a range completion stops`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(BibleReference(VERSION_ID, "GEN", 1, 1, 2))

            transport.complete()

            assertTrue(requestedChapters.isEmpty())
            assertFalse(transport.isAudible)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `fresh verse 1 with a late cue starts at 0, next goes to verse 2, and back to verse 1 uses the cue start`() =
        lyricsTest {
            chapter(
                "a",
                genesis1,
                listOf(AudioBibleTiming("GEN.1.1", 2_400, 9_000), AudioBibleTiming("GEN.1.2", 9_000, 15_000)),
                durationMilliseconds = 20_000,
            )
            val viewModel = viewModel()

            viewModel.openOn(genesis1)

            assertEquals(0, lastPlay.positionMilliseconds)
            assertEquals(
                1,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
            viewModel.onAction(Action.GoToVerse(isNext = true))
            assertEquals(9_000, transport.state.value.positionMilliseconds)
            assertEquals(
                2,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
            viewModel.onAction(Action.GoToVerse(isNext = false))
            assertEquals(2_400, transport.state.value.positionMilliseconds)
        }

    @Test
    fun `cues follow playback and a scrubber release, and a gap keeps the previous verse`() =
        lyricsTest {
            chapter(
                "a",
                genesis1,
                listOf(AudioBibleTiming("GEN.1.1", 200, 2_000), AudioBibleTiming("GEN.1.2", 3_000, 5_000)),
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            transport.tick(2_500)
            assertEquals(
                1,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
            transport.tick(3_100)
            assertEquals(
                2,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )

            viewModel.onAction(Action.Seek(500f / 6_000f))

            assertEquals(500, transport.state.value.positionMilliseconds)
            assertEquals(
                1,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
            assertTrue(transport.isAudible)
        }

    @Test
    fun `seeking while paused changes the verse and stays silent`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.TogglePlayback)

            viewModel.onAction(Action.Seek(4_000f / 6_000f))

            assertEquals(
                2,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
            assertFalse(transport.isAudible)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `position ticks inside one cue update progress without changing displayed verse or text`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            val initialVerse = viewModel.state.value.displayedVerse
            val initialText = viewModel.state.value.lyricsText

            transport.tick(500)
            transport.tick(1_500)
            transport.tick(2_500)

            assertEquals(initialVerse, viewModel.state.value.displayedVerse)
            assertEquals(initialText, viewModel.state.value.lyricsText)
            assertEquals(2_500, viewModel.state.value.positionMilliseconds)
            assertEquals(2_500f / 6_000f, viewModel.state.value.progressFraction, 0.001f)
        }

    @Test
    fun `a seek stays inside the recording`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.Seek(10f))
            assertEquals(6_000, transport.state.value.positionMilliseconds)

            viewModel.onAction(Action.Seek(-0.5f))
            assertEquals(0, transport.state.value.positionMilliseconds)
        }

    @Test
    fun `seek and progressFraction handle missing or zero-length recordings safely`() =
        lyricsTest {
            val viewModel = viewModel()
            assertEquals(0f, viewModel.state.value.progressFraction)
            viewModel.onAction(Action.Seek(0.5f))
            assertEquals(emptyList(), transport.seeks)

            chapter("a", genesis1, timings = null, durationMilliseconds = 0)
            viewModel.openOn(genesis1)
            assertEquals(0f, viewModel.state.value.progressFraction)
            assertFalse(viewModel.state.value.showsNarratorButton)
        }

    @Test
    fun `derived state properties expose verse ranges, narrator choices, and sleep timer choices`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b", isDramatized = true))
            chapter(
                "a",
                genesis1,
                timings =
                    listOf(
                        AudioBibleTiming("GEN.1.1", 200, 2_000),
                        AudioBibleTiming("GEN.1.2+GEN.1.4", 2_000, 4_000),
                        AudioBibleTiming("GEN.1.5+GEN.1.6", 4_000, 6_000),
                    ),
            )
            chapter("b", genesis1)
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)
            assertFalse(viewModel.state.value.isLyricsOpen)

            viewModel.onAction(Action.Open)
            assertTrue(viewModel.state.value.isLyricsOpen)
            assertTrue(viewModel.state.value.isVerseStepEnabled)
            assertFalse(viewModel.state.value.isWholeChapterText)
            assertEquals(emptyList(), viewModel.state.value.previousVerseRanges)
            assertEquals(listOf(2..2, 4..4), viewModel.state.value.nextVerseRanges)
            assertTrue(viewModel.state.value.showsNarratorButton)
            assertEquals(
                listOf(
                    NarratorChoice("a", "Narrator a", isDramatized = false, isSelected = true),
                    NarratorChoice("b", "Narrator b", isDramatized = true, isSelected = false),
                ),
                viewModel.state.value.narratorChoices,
            )
            assertTrue(
                viewModel.state.value.sleepTimerChoices
                    .first { it.duration == null }
                    .isArmed,
            )

            viewModel.onAction(Action.SetSleepTimer(15.minutes))
            assertFalse(
                viewModel.state.value.sleepTimerChoices
                    .first { it.duration == null }
                    .isArmed,
            )
            assertTrue(
                viewModel.state.value.sleepTimerChoices
                    .first { it.duration == 15.minutes }
                    .isArmed,
            )

            viewModel.onAction(Action.GoToVerse(isNext = true))
            assertEquals(listOf(1..1), viewModel.state.value.previousVerseRanges)
            assertEquals(listOf(5..6), viewModel.state.value.nextVerseRanges)
        }

    @Test
    fun `an untimed whole chapter plays from 0 through its length and shows the chapter text without verse steps`() =
        lyricsTest {
            catalog(audioBible("a", hasTimings = false))
            chapter("a", genesis1, timings = null)
            val viewModel = viewModel()

            viewModel.openOn(genesis1)

            assertEquals(0, lastPlay.positionMilliseconds)
            assertEquals(0, viewModel.active.recording?.startMilliseconds)
            assertEquals(6_000, viewModel.active.recording?.endMilliseconds)
            assertFalse(viewModel.active.showsVerseControls)
            assertEquals("In the beginning Empty", viewModel.state.value.lyricsText)
            viewModel.onAction(Action.GoToVerse(isNext = true))
            assertEquals(0, transport.state.value.positionMilliseconds)
        }

    @Test
    fun `a range without exact coverage is unavailable`() =
        lyricsTest {
            val viewModel = viewModel()

            viewModel.showInReader(genesis1Verses1To3)

            assertEquals(ReaderLyricsPhase.Idle(Availability.Unavailable), viewModel.state.value.phase)
        }

    @Test
    fun `the selection sees the reader reference and the catalog in server order`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"), audioBible("c"))
            chapter("b", genesis1)
            chapter("c", genesis1)
            val seen = mutableListOf<Pair<BibleReference, List<String>>>()
            val viewModel =
                viewModel(selection = { reference, audioBibles ->
                    seen += reference to audioBibles.map(AudioBible::id)
                    listOf(audioBibles[2], audioBible("unknown"), audioBibles[1], audioBibles[2])
                })

            viewModel.openOn(genesis1)

            assertEquals(listOf(genesis1 to listOf("a", "b", "c")), seen)
            assertEquals(
                listOf("c", "b"),
                viewModel.active.narrators.known
                    .map { it.id },
            )
            assertEquals("c", lastPlay.recordingId)
        }

    @Test
    fun `an empty selection hides audio`() =
        lyricsTest {
            val viewModel = viewModel(selection = { _, _ -> emptyList() })

            viewModel.showInReader(genesis1)

            assertFalse(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `the retained narrator plays the next chapter until a new version drops it`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter("b", genesis1)
            chapter("b", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b"))

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            assertEquals("b", lastPlay.recordingId)

            viewModel.onAction(Action.Back)
            val otherVersion = BibleReference(222, "GEN", 2)
            catalog(audioBible("a", versionId = 222), audioBible("b", versionId = 222), versionId = 222)
            viewModel.showInReader(otherVersion)
            viewModel.onAction(Action.Open)
            assertEquals("a", lastPlay.recordingId)
        }

    @Test
    fun `a narrator switch keeps the verse and playing`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            chapter(
                "b",
                genesis1,
                listOf(AudioBibleTiming("GEN.1.1", 500, 4_000), AudioBibleTiming("GEN.1.2", 4_000, 7_000)),
                durationMilliseconds = 8_000,
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)

            viewModel.onAction(Action.SelectNarrator("b"))

            assertEquals(FakeBibleAudioTransport.Play("b", genesis1, 4_000, true, Thread.currentThread()), lastPlay)
            assertEquals(
                2,
                viewModel.state.value.displayedVerse
                    ?.references
                    ?.single()
                    ?.verseStart,
            )
        }

    @Test
    fun `a narrator switch without the verse's cue starts the recording, and a paused switch stays silent`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b", hasTimings = false))
            chapter("b", genesis1, timings = null)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            transport.tick(3_500)
            viewModel.onAction(Action.TogglePlayback)

            viewModel.onAction(Action.SelectNarrator("b"))

            assertEquals(FakeBibleAudioTransport.Play("b", genesis1, 0, false, Thread.currentThread()), lastPlay)
            assertFalse(transport.isAudible)
        }

    @Test
    fun `the preferred recording plays while other requests are held, and releasing them does not play again`() =
        lyricsTest {
            catalog(audioBible("a"), audioBible("b"))
            val heldB = holdChapter("b", genesis1)
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)

            viewModel.onAction(Action.Open)
            assertIs<NarratorList.Partial>(viewModel.active.narrators)
            heldB.complete(audioChapter("b", genesis1))
            settle()

            assertEquals(1, transport.plays.size)
            assertEquals(NarratorList.Settled(viewModel.active.narrators.known), viewModel.active.narrators)
            assertEquals(
                listOf("a", "b"),
                viewModel.active.narrators.known
                    .map { it.id },
            )
        }

    @Test
    fun `loading, opening, and playing an automatic narrator across chapters save nothing`() =
        lyricsTest {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            val viewModel = viewModel()

            viewModel.openOn(genesis1)
            goToNextChapter(viewModel)
            viewModel.onAction(Action.Back)
            viewModel.onAction(Action.Open)

            assertEquals(listOf("a", "a", "a"), transport.plays.map { it.recordingId })
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `restoring the saved narrator plays it across chapters without saving it again`() =
        lyricsTest(storageWithSaved("stable-b")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            val viewModel = viewModel()

            viewModel.openOn(genesis1)
            goToNextChapter(viewModel)

            assertEquals(listOf("b", "b"), transport.plays.map { it.recordingId })
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a selected narrator plays after a relaunch under its new id with the others still selectable`() =
        lyricsTest { scope ->
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b-old", stableId = "stable-b"))
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b-old"))
            assertEquals("stable-b", savedStableId)

            with(ReaderLyricsFixture(scope, storage)) {
                playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b-new", stableId = "stable-b"))
                val relaunched = viewModel()
                relaunched.openOn(genesis1)

                assertEquals(listOf("b-new"), transport.plays.map { it.recordingId })
                assertEquals(
                    listOf("b-new", "a"),
                    relaunched.active.narrators.known
                        .map { it.id },
                )

                relaunched.onAction(Action.SelectNarrator("a"))
                assertEquals("a", lastPlay.recordingId)
                assertEquals("stable-a", savedStableId)
            }
        }

    @Test
    fun `selecting the narrator that already plays saves it without playing it again`() =
        lyricsTest {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.SelectNarrator("a"))

            assertEquals("stable-a", savedStableId)
            assertEquals(1, transport.plays.size)
        }

    @Test
    fun `selecting an unknown narrator changes neither the saved narrator nor playback`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.SelectNarrator("unknown"))

            assertEquals(emptyList(), storage.writtenKeys)
            assertEquals("a", viewModel.active.recording?.id)
            assertEquals(1, transport.plays.size)
        }

    private fun assertNarratorWithoutStableIdLastsForTheSession(stableId: String?) =
        lyricsTest(storageWithSaved("stable-a")) { scope ->
            val audioBibles = arrayOf(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = stableId))
            playableCatalog(*audioBibles)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            assertEquals("a", lastPlay.recordingId)

            viewModel.onAction(Action.SelectNarrator("b"))
            assertEquals("b", lastPlay.recordingId)
            goToNextChapter(viewModel)
            assertEquals("b", lastPlay.recordingId)
            viewModel.onAction(Action.Back)
            viewModel.onAction(Action.Open)
            goToNextChapter(viewModel)

            assertEquals(exodus1, lastPlay.reference)
            assertEquals("b", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)

            with(ReaderLyricsFixture(scope, storage)) {
                playableCatalog(*audioBibles)
                viewModel().openOn(genesis1)

                assertEquals("a", lastPlay.recordingId)
                assertEquals("stable-a", savedStableId)
            }
        }

    @Test
    fun `a selected narrator with a null stable id lasts for the session and leaves the saved one`() =
        assertNarratorWithoutStableIdLastsForTheSession(stableId = null)

    @Test
    fun `a selected narrator with an empty stable id lasts for the session and leaves the saved one`() =
        assertNarratorWithoutStableIdLastsForTheSession(stableId = "")

    @Test
    fun `a selected narrator with a whitespace stable id lasts for the session and leaves the saved one`() =
        assertNarratorWithoutStableIdLastsForTheSession(stableId = " ")

    @Test
    fun `selecting the playing fallback without a stable id keeps it when the saved narrator is playable again`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b"))
            noChapter("a", genesis1)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.SelectNarrator("b"))
            goToNextChapter(viewModel)

            assertEquals(listOf("b", "b"), transport.plays.map { it.recordingId })
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a narrator selected after one without a stable id is saved and plays the next chapter`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(
                audioBible("a", stableId = "stable-a"),
                audioBible("b"),
                audioBible("c", stableId = "stable-c"),
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b"))

            viewModel.onAction(Action.SelectNarrator("c"))
            goToNextChapter(viewModel)

            assertEquals("c", lastPlay.recordingId)
            assertEquals("stable-c", savedStableId)
        }

    @Test
    fun `a session-only narrator the selection leaves out falls back to the saved narrator on that load`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(
                audioBible("c", stableId = "stable-c"),
                audioBible("b"),
                audioBible("a", stableId = "stable-a"),
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b"))
            assertEquals("b", lastPlay.recordingId)

            viewModel.onAction(Action.UpdateAudioBibleSelection { _, catalog -> catalog.filter { it.id != "b" } })
            goToNextChapter(viewModel)

            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a session-only narrator dropped from the catalog falls back to the saved narrator on that load`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(
                audioBible("c", stableId = "stable-c"),
                audioBible("b"),
                audioBible("a", stableId = "stable-a"),
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b"))
            assertEquals("b", lastPlay.recordingId)

            playableCatalog(audioBible("c", stableId = "stable-c"), audioBible("a", stableId = "stable-a"))
            goToNextChapter(viewModel)

            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a session-only narrator without the chapter falls back to the saved narrator on that load`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(
                audioBible("c", stableId = "stable-c"),
                audioBible("b"),
                audioBible("a", stableId = "stable-a"),
            )
            noChapter("b", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b"))

            goToNextChapter(viewModel)

            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a selected narrator without a stable id yields to the saved one in another version and after returning`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("b"), audioBible("a", stableId = "stable-a"))
            catalog(
                audioBible("b", versionId = 222),
                audioBible("a", versionId = 222, stableId = "stable-a"),
                versionId = 222,
            )
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.SelectNarrator("b"))
            assertEquals("b", lastPlay.recordingId)

            viewModel.openOn(BibleReference(222, "GEN", 1))
            assertEquals("a", lastPlay.recordingId)
            assertEquals(222, lastPlay.reference.versionId)

            viewModel.openOn(genesis2)
            assertEquals("a", lastPlay.recordingId)
            assertEquals(genesis2, lastPlay.reference)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a saved narrator the selection leaves out falls back, and plays again once the selection allows it`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            val viewModel = viewModel(selection = { _, catalog -> catalog.filter { it.id == "b" } })
            viewModel.openOn(genesis1)
            assertEquals("b", lastPlay.recordingId)
            assertEquals("stable-a", savedStableId)

            viewModel.onAction(Action.UpdateAudioBibleSelection { _, catalog -> catalog.sortedByDescending { it.id } })
            goToNextChapter(viewModel)

            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a saved narrator without the chapter falls back, and plays again on a chapter it has`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("a", stableId = "stable-a"), audioBible("b", stableId = "stable-b"))
            noChapter("a", genesis1)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            assertEquals("b", lastPlay.recordingId)
            assertEquals("stable-a", savedStableId)

            goToNextChapter(viewModel)

            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `an untimed saved narrator falls back on a verse range, and plays again on a whole chapter`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(
                audioBible("a", hasTimings = false, stableId = "stable-a"),
                audioBible("b", stableId = "stable-b"),
            )
            chapter("a", genesis2, timings = null)
            val viewModel = viewModel()
            viewModel.openOn(BibleReference(VERSION_ID, "GEN", 1, verseStart = 1, verseEnd = 2))
            assertEquals("b", lastPlay.recordingId)
            assertEquals("stable-a", savedStableId)

            viewModel.openOn(genesis2)

            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `a saved narrator another version does not list falls back there, and plays again on return`() =
        lyricsTest(storageWithSaved("stable-a")) {
            playableCatalog(audioBible("b", stableId = "stable-b"), audioBible("a", stableId = "stable-a"))
            catalog(audioBible("c", versionId = 222, stableId = "stable-c"), versionId = 222)
            chapter("c", genesis1)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            assertEquals("a", lastPlay.recordingId)

            viewModel.openOn(BibleReference(222, "GEN", 1))
            assertEquals("c", lastPlay.recordingId)
            assertEquals("stable-a", savedStableId)

            viewModel.openOn(genesis2)
            assertEquals("a", lastPlay.recordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    private fun assertBlankSavedStableIdMatchesNothing(blank: String) =
        lyricsTest(storageWithSaved(blank)) {
            playableCatalog(
                audioBible("a", stableId = "stable-a"),
                audioBible("b", stableId = null),
                audioBible("c", stableId = blank),
            )
            val viewModel = viewModel()

            viewModel.showInReader(genesis1)

            assertEquals("a", viewModel.playableRecordingId)
            assertEquals(emptyList(), storage.writtenKeys)
        }

    @Test
    fun `an empty saved stable id does not match a recording with a null or empty one`() =
        assertBlankSavedStableIdMatchesNothing("")

    @Test
    fun `a whitespace saved stable id does not match a recording with a null or whitespace one`() =
        assertBlankSavedStableIdMatchesNothing(" ")
}
