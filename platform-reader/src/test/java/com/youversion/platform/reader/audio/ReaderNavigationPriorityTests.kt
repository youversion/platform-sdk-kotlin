package com.youversion.platform.reader.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** The version whose metadata each test holds back. */
private val otherVersion =
    BibleVersion(
        id = VERSION_ID + 1,
        abbreviation = "ESV",
        bookCodes = testVersion.bookCodes,
        books = testVersion.books,
    )

private val genesis1Verses1To2 = BibleReference(VERSION_ID, "GEN", 1, verseStart = 1, verseEnd = 2)

/** The audio session and the reader it moves, with a version the reader is asked for while a chapter plays. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderNavigationPriorityTests {
    private val mainDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BibleReaderTheme.selectedColorScheme.value = null
    }

    /** A reader on the first version with its audio playing, and the response for [otherVersion] held back. */
    private class Session(
        val fixture: ReaderLyricsFixture,
        val scope: TestScope,
        reference: BibleReference,
        audioMode: BibleReaderAudioMode,
    ) {
        val otherVersionResponse = CompletableDeferred<BibleVersion>()
        val transport = fixture.transport

        private val versionRepository =
            mockk<BibleVersionRepository>(relaxed = true) {
                coEvery { version(testVersion.id) } returns testVersion
                coEvery { version(otherVersion.id) } coAnswers { otherVersionResponse.await() }
            }

        val reader =
            BibleReaderViewModel(
                bibleReference = reference,
                fontDefinitionProvider = null,
                bibleVersionRepository = versionRepository,
                bibleReaderRepository =
                    mockk(relaxed = true) {
                        every { produceBibleReference(any()) } returns reference
                        every { nextChapter(any(), genesis1) } returns genesis2
                        every { previousChapter(any(), genesis2) } returns genesis1
                    },
                userSettingsRepository = mockk(relaxed = true),
                bibleChapterRepository = mockk(relaxed = true),
                languageRepository = mockk(relaxed = true),
                bibleHighlightsRepository =
                    mockk(relaxed = true) { every { highlights } returns MutableStateFlow(emptyList()) },
                copyManager = mockk(relaxed = true),
                shareManager = mockk(relaxed = true),
            )

        val audio =
            fixture.viewModel(
                audioMode = audioMode,
                passageHost = readerPassageHost(reader),
            )

        val playedReferences: List<BibleReference>
            get() = transport.plays.map { it.reference }

        init {
            reader.onAction(BibleReaderViewModel.Action.SwitchToVersion(testVersion.id))
            fixture.settle()
            audio.onAction(Action.Open)
            assertTrue(transport.isAudible)
        }

        fun chooseOtherVersion() {
            reader.onAction(BibleReaderViewModel.Action.SwitchToVersion(otherVersion.id))
            fixture.settle()
        }

        fun endChapter() {
            transport.complete()
            fixture.settle()
        }

        fun loadOtherVersion() {
            otherVersionResponse.complete(otherVersion)
            fixture.settle()
        }

        fun failOtherVersion() {
            otherVersionResponse.completeExceptionally(IOException("offline"))
            fixture.settle()
        }
    }

    private fun sessionTest(
        reference: BibleReference = genesis1,
        audioMode: BibleReaderAudioMode = BibleReaderAudioMode.Drawer,
        block: suspend Session.() -> Unit,
    ) = runTest(mainDispatcher) {
        val fixture = ReaderLyricsFixture(this)
        listOf("a" to testVersion.id, "c" to otherVersion.id).forEach { (id, versionId) ->
            fixture.catalog(audioBible(id, versionId = versionId), versionId = versionId)
            listOf(genesis1, genesis2, exodus1).forEach { fixture.chapter(id, it) }
        }
        Session(fixture, this, reference, audioMode).block()
    }

    private val BibleReference.inOtherVersion: BibleReference
        get() = withVersionId(otherVersion.id)

    /** Whether the reader and the session are on [reference], whose recording is loaded but silent. */
    private fun Session.assertSilentOn(reference: BibleReference) {
        assertEquals(reference, reader.state.value.bibleReference)
        assertEquals(
            reference,
            audio.state.value.recording
                ?.reference,
        )
        assertFalse(transport.isAudible && transport.state.value.activeOwnerId != CARD)
        assertFalse(audio.state.value.showsPause)
    }

    private fun Session.assertPlaying(reference: BibleReference) {
        assertEquals(reference, reader.state.value.bibleReference)
        assertEquals(reference, playedReferences.last())
        assertTrue(transport.isAudible)
        assertTrue(audio.state.value.showsPause)
    }

    @Test
    fun `a version chosen before the chapter ends plays once it loads, and the chapter does not move on`() =
        sessionTest {
            chooseOtherVersion()

            endChapter()

            assertEquals(genesis1, reader.state.value.bibleReference)
            assertEquals(listOf(genesis1), playedReferences)
            assertTrue(audio.state.value.showsPause)

            loadOtherVersion()

            assertPlaying(genesis1.inOtherVersion)
            assertEquals(listOf(genesis1, genesis1.inOtherVersion), playedReferences)
            assertTrue(audio.state.value.isDrawerExpanded)
        }

    @Test
    fun `a chapter that ends with no navigation pending plays the next one`() =
        sessionTest {
            endChapter()

            assertPlaying(genesis2)
        }

    @Test
    fun `the last chapter and a verse range also keep playing into the version that was chosen`() {
        listOf(exodus1, genesis1Verses1To2).forEach { reference ->
            sessionTest(reference = reference) {
                chooseOtherVersion()
                endChapter()

                loadOtherVersion()

                assertPlaying(reference.inOtherVersion)
            }
        }
    }

    @Test
    fun `whatever withdraws the wish to listen while the version loads leaves it silent`() {
        listOf<Pair<String, Session.() -> Unit>>(
            "pause before the end" to {
                audio.onAction(Action.TogglePlayback)
                endChapter()
            },
            "pause after the end" to {
                endChapter()
                audio.onAction(Action.TogglePlayback)
            },
            "sleep timer after the end" to {
                audio.onAction(Action.SetSleepTimer(5.minutes))
                endChapter()
                fixture.elapsedRealtimeMilliseconds = 5.minutes.inWholeMilliseconds
                scope.advanceTimeBy(5.minutes)
                scope.runCurrent()
            },
            "a card that played after the end" to {
                endChapter()
                transport.playCard(CARD)
                transport.stop(CARD)
            },
        ).forEach { (name, withdraw) ->
            sessionTest {
                chooseOtherVersion()
                withdraw()
                assertFalse(audio.state.value.showsPause, name)

                loadOtherVersion()

                assertSilentOn(genesis1.inOtherVersion)
                assertEquals(listOf(genesis1), playedReferences, name)
            }
        }
    }

    @Test
    fun `Play after a pause made while the version loads starts the ended chapter again`() =
        sessionTest {
            chooseOtherVersion()
            endChapter()
            audio.onAction(Action.TogglePlayback)

            audio.onAction(Action.TogglePlayback)

            assertPlaying(genesis1)
            assertEquals(0, transport.plays.last().positionMilliseconds)
            loadOtherVersion()
            assertPlaying(genesis1.inOtherVersion)
        }

    @Test
    fun `a session closed while the version loads does not play it`() =
        sessionTest {
            chooseOtherVersion()
            endChapter()
            audio.onAction(Action.Release)

            loadOtherVersion()

            assertEquals(genesis1.inOtherVersion, reader.state.value.bibleReference)
            assertEquals(listOf(genesis1), playedReferences)
            assertTrue(audio.state.value.showsOpenButton)
        }

    @Test
    fun `a narrator selected while the version loads still lets it play`() =
        sessionTest {
            fixture.catalog(audioBible("a"), audioBible("b"))
            listOf(genesis1, genesis2).forEach { fixture.chapter("b", it) }
            audio.onAction(Action.GoToAdjacentChapter(isNext = true))
            fixture.settle()
            chooseOtherVersion()
            endChapter()

            audio.onAction(Action.SelectNarrator("b"))

            assertEquals(
                "b",
                audio.state.value.recording
                    ?.id,
            )
            loadOtherVersion()
            assertPlaying(genesis2.inOtherVersion)
        }

    @Test
    fun `a version that fails to load after the chapter ended lets the next chapters play`() =
        sessionTest {
            chooseOtherVersion()
            endChapter()

            failOtherVersion()

            assertPlaying(genesis2)
            endChapter()
            assertPlaying(exodus1)
        }

    @Test
    fun `asking for the chapter already shown, while another version loads, keeps the ended chapter from moving on`() {
        val verse20 = BibleReference(VERSION_ID, "GEN", 1, 20)
        listOf(BibleReaderAudioMode.Drawer, BibleReaderAudioMode.Lyrics).forEach { audioMode ->
            listOf(
                BibleReaderViewModel.Action.GoToSearchResult(verse20),
                BibleReaderViewModel.Action.SelectReference(genesis1),
                BibleReaderViewModel.Action.SwitchToVersion(VERSION_ID),
            ).forEach { selection ->
                sessionTest(audioMode = audioMode) {
                    chooseOtherVersion()
                    endChapter()

                    reader.onAction(selection)
                    fixture.settle()
                    loadOtherVersion()

                    assertSilentOn(genesis1)
                    assertEquals(listOf(genesis1), playedReferences, "$selection in $audioMode")
                    assertFalse(reader.state.value.isNavigationPending)

                    audio.onAction(Action.TogglePlayback)
                    assertPlaying(genesis1)
                    endChapter()
                    assertPlaying(genesis2)
                }
            }
        }
    }

    @Test
    fun `a version that fails to load after a search result in the same chapter does not bring the next chapter`() =
        sessionTest {
            chooseOtherVersion()
            endChapter()
            reader.onAction(
                BibleReaderViewModel.Action.GoToSearchResult(BibleReference(VERSION_ID, "GEN", 1, 20)),
            )
            fixture.settle()
            chooseOtherVersion()

            failOtherVersion()

            assertSilentOn(genesis1)
            assertEquals(listOf(genesis1), playedReferences)
        }

    @Test
    fun `a search result in the same chapter before it ends does not hold back the next chapter`() =
        sessionTest {
            chooseOtherVersion()
            reader.onAction(
                BibleReaderViewModel.Action.GoToSearchResult(BibleReference(VERSION_ID, "GEN", 1, 20)),
            )
            fixture.settle()
            assertPlaying(genesis1)

            endChapter()

            assertPlaying(genesis2)
        }

    @Test
    fun `a card that plays while the chosen version's audio is looked up leaves that version silent`() {
        listOf(false, true).forEach { isCardStopped ->
            sessionTest {
                val recording = fixture.holdChapter("c", genesis1)
                chooseOtherVersion()
                loadOtherVersion()
                assertTrue(audio.state.value.showsPause)

                transport.playCard(CARD)
                assertFalse(audio.state.value.showsPause)
                if (isCardStopped) transport.stop(CARD)
                recording.complete(fixture.audioChapter("c", genesis1))
                fixture.settle()

                assertSilentOn(genesis1.inOtherVersion)
                assertEquals(listOf(genesis1), playedReferences)
            }
        }
    }

    @Test
    fun `a card that plays while the next chapter's audio is looked up leaves that chapter silent`() {
        listOf(BibleReaderAudioMode.Drawer, BibleReaderAudioMode.Lyrics).forEach { audioMode ->
            listOf<Session.() -> Unit>(
                { audio.onAction(Action.GoToAdjacentChapter(isNext = true)) },
                { endChapter() },
            ).forEach { moveOn ->
                sessionTest(audioMode = audioMode) {
                    val recording = fixture.holdChapter("a", genesis2)
                    moveOn()
                    fixture.settle()
                    assertTrue(audio.state.value.showsPause)

                    transport.playCard(CARD)
                    transport.stop(CARD)
                    recording.complete(fixture.audioChapter("a", genesis2))
                    fixture.settle()

                    assertSilentOn(genesis2)
                    assertEquals(listOf(genesis1), playedReferences)
                }
            }
        }
    }

    @Test
    fun `Play pressed after a card took over still plays the chapter once its audio is found and the card stops`() =
        sessionTest {
            val recording = fixture.holdChapter("a", genesis2)
            audio.onAction(Action.GoToAdjacentChapter(isNext = true))
            fixture.settle()
            transport.playCard(CARD)

            audio.onAction(Action.TogglePlayback)
            transport.tick(1_000)
            assertTrue(audio.state.value.showsPause)
            transport.stop(CARD)
            recording.complete(fixture.audioChapter("a", genesis2))
            fixture.settle()

            assertPlaying(genesis2)
        }

    @Test
    fun `a card that resumes after Play was pressed leaves the chapter silent once its audio is found`() =
        sessionTest {
            val recording = fixture.holdChapter("a", genesis2)
            audio.onAction(Action.GoToAdjacentChapter(isNext = true))
            fixture.settle()
            transport.playCard(CARD)
            transport.pause(CARD)
            audio.onAction(Action.TogglePlayback)
            assertTrue(audio.state.value.showsPause)

            transport.resume(CARD)
            assertFalse(audio.state.value.showsPause)
            transport.stop(CARD)
            recording.complete(fixture.audioChapter("a", genesis2))
            fixture.settle()

            assertSilentOn(genesis2)
            assertEquals(listOf(genesis1), playedReferences)
        }

    @Test
    fun `a card that pauses after Play was pressed does not stop the chapter from playing`() =
        sessionTest {
            val recording = fixture.holdChapter("a", genesis2)
            audio.onAction(Action.GoToAdjacentChapter(isNext = true))
            fixture.settle()
            transport.playCard(CARD)
            audio.onAction(Action.TogglePlayback)

            transport.pause(CARD)
            assertTrue(audio.state.value.showsPause)
            transport.stop(CARD)
            recording.complete(fixture.audioChapter("a", genesis2))
            fixture.settle()

            assertPlaying(genesis2)
        }

    @Test
    fun `a version that fails to load before the chapter ends does not hold back the next chapter`() =
        sessionTest {
            chooseOtherVersion()
            failOtherVersion()
            assertPlaying(genesis1)

            endChapter()

            assertPlaying(genesis2)
        }

    @Test
    fun `a version that fails to load after a pause leaves the ended chapter silent`() =
        sessionTest {
            chooseOtherVersion()
            endChapter()
            audio.onAction(Action.TogglePlayback)

            failOtherVersion()

            assertSilentOn(genesis1)
            assertEquals(listOf(genesis1), playedReferences)
        }

    @Test
    fun `a version that fails to load after the last chapter ended leaves it silent at its end`() =
        sessionTest(reference = exodus1) {
            chooseOtherVersion()
            endChapter()

            failOtherVersion()

            assertSilentOn(exodus1)
            assertEquals(1f, audio.state.value.progressFraction)
        }

    @Test
    fun `a version that fails after the sleep deadline, before the timer runs, leaves the ended chapter silent`() =
        sessionTest {
            audio.onAction(Action.SetSleepTimer(5.minutes))
            chooseOtherVersion()
            endChapter()
            fixture.elapsedRealtimeMilliseconds = 5.minutes.inWholeMilliseconds

            failOtherVersion()

            assertSilentOn(genesis1)
            assertEquals(listOf(genesis1), playedReferences)
            assertEquals(Sleep.Off, (audio.state.value.phase as ReaderLyricsPhase.Active).sleep)
        }

    @Test
    fun `a version that arrives after the sleep deadline, before the timer runs, loads paused`() =
        sessionTest {
            val recording = fixture.holdChapter("c", genesis1)
            audio.onAction(Action.SetSleepTimer(5.minutes))
            chooseOtherVersion()
            endChapter()
            fixture.elapsedRealtimeMilliseconds = 5.minutes.inWholeMilliseconds

            loadOtherVersion()

            assertFalse(audio.state.value.showsPause)
            assertEquals(Sleep.Off, (audio.state.value.phase as ReaderLyricsPhase.Active).sleep)
            recording.complete(fixture.audioChapter("c", genesis1))
            fixture.settle()
            assertSilentOn(genesis1.inOtherVersion)
            assertEquals(listOf(genesis1), playedReferences)
        }

    @Test
    fun `a version that fails before the sleep deadline still plays the next chapter`() =
        sessionTest {
            audio.onAction(Action.SetSleepTimer(5.minutes))
            chooseOtherVersion()
            endChapter()
            fixture.elapsedRealtimeMilliseconds = 5.minutes.inWholeMilliseconds - 1

            failOtherVersion()

            assertPlaying(genesis2)
        }

    @Test
    fun `the reader's own chapter arrow plays its chapter in place of the version that is loading`() {
        listOf(
            BibleReaderViewModel.Action.GoToNextChapter to (genesis1 to genesis2),
            BibleReaderViewModel.Action.GoToPreviousChapter to (genesis2 to genesis1),
        ).forEach { (arrow, move) ->
            val (start, destination) = move
            sessionTest(reference = start) {
                chooseOtherVersion()
                endChapter()

                reader.onAction(arrow)
                fixture.settle()
                loadOtherVersion()

                assertPlaying(destination)
                assertEquals(listOf(start, destination), playedReferences)
            }
        }
    }

    @Test
    fun `a chapter step the listener makes replaces the version that is loading`() {
        listOf(false, true).forEach { isChapterEnded ->
            sessionTest {
                chooseOtherVersion()
                if (isChapterEnded) endChapter()

                audio.onAction(Action.GoToAdjacentChapter(isNext = true))
                fixture.settle()
                assertPlaying(genesis2)

                loadOtherVersion()
                assertPlaying(genesis2)
                assertFalse(reader.state.value.isNavigationPending)
            }
        }
    }

    @Test
    fun `in Lyrics, a version chosen before the chapter ends closes Lyrics once it loads`() =
        sessionTest(audioMode = BibleReaderAudioMode.Lyrics) {
            chooseOtherVersion()
            endChapter()
            assertEquals(genesis1, reader.state.value.bibleReference)
            assertTrue(audio.state.value.isLyricsOpen)

            loadOtherVersion()

            assertEquals(genesis1.inOtherVersion, reader.state.value.bibleReference)
            assertEquals(listOf(genesis1), playedReferences)
            assertTrue(audio.state.value.showsOpenButton)
        }

    private companion object {
        const val CARD = "card"
    }
}
