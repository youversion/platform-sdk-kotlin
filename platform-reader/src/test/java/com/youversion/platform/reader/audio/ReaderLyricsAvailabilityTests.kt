package com.youversion.platform.reader.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import io.mockk.coEvery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertTrue

private const val OTHER_VERSION_ID = 222

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderLyricsAvailabilityTests {
    private val mainDispatcher = UnconfinedTestDispatcher()

    private val destinations =
        listOf(
            Destination("chapter change", "a", genesis2, testVersion),
            Destination("book change", "a", exodus1, testVersion),
            Destination(
                name = "version change",
                audioId = "other",
                reference = BibleReference(OTHER_VERSION_ID, "GEN", 1),
                version = BibleVersion(id = OTHER_VERSION_ID, abbreviation = "KJV", books = testVersion.books),
            ),
        )

    private val ReaderLyricsViewModel.playButtonState: PlayButtonState
        get() = state.value.playButtonState

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun lyricsTest(block: suspend ReaderLyricsFixture.() -> Unit) =
        runTest(mainDispatcher) {
            val fixture = ReaderLyricsFixture(this)
            fixture.catalog(audioBible("a"))
            fixture.catalog(audioBible("other", versionId = OTHER_VERSION_ID), versionId = OTHER_VERSION_ID)
            fixture.chapter("a", genesis1)
            fixture.chapter("a", genesis2)
            fixture.chapter("a", exodus1)
            fixture.block()
        }

    /** Moves from Genesis 1 to each destination while its lookup is held, then releases it. */
    private fun assertDelayedTransition(
        hasAudioBefore: Boolean,
        hasAudioAfter: Boolean,
        whilePending: PlayButtonState,
        whenSettled: PlayButtonState,
    ) = destinations.forEach { destination ->
        lyricsTest {
            if (!hasAudioBefore) noChapter("a", genesis1)
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)
            assertEquals(hasAudioBefore, viewModel.state.value.isPlayButtonEnabled, destination.name)
            val held = holdChapter(destination.audioId, destination.reference)

            viewModel.showInReader(destination.reference, destination.version)

            assertEquals(whilePending, viewModel.playButtonState, destination.name)
            viewModel.onAction(Action.Open)
            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase, destination.name)

            held.complete(audioChapter(destination.audioId, destination.reference).takeIf { hasAudioAfter })
            settle()

            assertEquals(whenSettled, viewModel.playButtonState, destination.name)
            assertTrue(transport.plays.isEmpty(), destination.name)
        }
    }

    @Test
    fun `from no audio to audio, Play stays hidden until the lookup finds a recording`() =
        assertDelayedTransition(
            hasAudioBefore = false,
            hasAudioAfter = true,
            whilePending = PlayButtonState.Hidden,
            whenSettled = PlayButtonState.Enabled,
        )

    @Test
    fun `from no audio to no audio, Play never shows`() =
        assertDelayedTransition(
            hasAudioBefore = false,
            hasAudioAfter = false,
            whilePending = PlayButtonState.Hidden,
            whenSettled = PlayButtonState.Hidden,
        )

    @Test
    fun `from audio to audio, Play stays in place, disabled until the lookup finishes, and cannot start audio`() =
        assertDelayedTransition(
            hasAudioBefore = true,
            hasAudioAfter = true,
            whilePending = PlayButtonState.Disabled,
            whenSettled = PlayButtonState.Enabled,
        )

    @Test
    fun `from audio to no audio, Play stays disabled until the lookup finishes, then hides`() =
        assertDelayedTransition(
            hasAudioBefore = true,
            hasAudioAfter = false,
            whilePending = PlayButtonState.Disabled,
            whenSettled = PlayButtonState.Hidden,
        )

    @Test
    fun `the first lookup keeps Play hidden until it finds a recording`() =
        lyricsTest {
            val held = holdChapter("a", genesis1)
            val viewModel = viewModel()
            assertFalse(viewModel.state.value.showsPlayButton)

            viewModel.showInReader(genesis1)
            assertFalse(viewModel.state.value.showsPlayButton)

            held.complete(audioChapter("a", genesis1))
            settle()
            assertTrue(viewModel.state.value.showsPlayButton)
            assertTrue(viewModel.state.value.isPlayButtonEnabled)
        }

    @Test
    fun `two quick changes keep Play disabled from the last finished lookup, whatever the superseded one finds`() =
        lyricsTest {
            val heldGenesis2 = holdChapter("a", genesis2)
            val heldExodus1 = holdChapter("a", exodus1)
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)

            viewModel.showInReader(genesis2)
            viewModel.showInReader(exodus1)
            assertEquals(PlayButtonState.Disabled, viewModel.playButtonState)

            heldGenesis2.complete(null)
            settle()
            assertEquals(PlayButtonState.Disabled, viewModel.playButtonState)

            heldExodus1.complete(audioChapter("a", exodus1))
            settle()
            assertEquals(PlayButtonState.Enabled, viewModel.playButtonState)
        }

    @Test
    fun `two quick changes after a chapter without audio keep Play hidden`() =
        lyricsTest {
            noChapter("a", genesis1)
            holdChapter("a", genesis2)
            holdChapter("a", exodus1)
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)

            viewModel.showInReader(genesis2)
            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)
            viewModel.showInReader(exodus1)
            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)
        }

    @Test
    fun `a book intro hides Play at once, and a late result for the chapter before it does not bring Play back`() =
        lyricsTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)
            viewModel.showInReader(genesis2)
            assertEquals(PlayButtonState.Disabled, viewModel.playButtonState)

            viewModel.showInReader(null)
            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)

            held.complete(audioChapter("a", genesis2))
            settle()
            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)
        }

    @Test
    fun `a lookup that fails hides Play`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.showInReader(genesis1)
            coEvery { api.chapter("a", "GEN", "2") } throws IllegalStateException("offline")

            viewModel.showInReader(genesis2)

            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)
        }

    @Test
    fun `with Lyrics open, Play is disabled while a chapter loads, and stays so on closing`() =
        lyricsTest {
            val held = holdChapter("a", genesis2)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            assertEquals(PlayButtonState.Enabled, viewModel.playButtonState)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            assertEquals(PlayButtonState.Disabled, viewModel.playButtonState)

            viewModel.onAction(Action.Back)
            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            assertEquals(PlayButtonState.Disabled, viewModel.playButtonState)

            held.complete(audioChapter("a", genesis2))
            settle()
            assertEquals(PlayButtonState.Enabled, viewModel.playButtonState)
        }

    @Test
    fun `closing while a chapter request is pending looks the reader's chapter up again`() =
        lyricsTest {
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.onAction(Action.Release)
            settle()

            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            assertEquals(PlayButtonState.Enabled, viewModel.playButtonState)
            assertTrue(viewModel.state.value.showsOpenButton)
        }

    @Test
    fun `a chapter change that closes Lyrics keeps Play disabled while the new chapter is looked up`() =
        lyricsTest {
            holdChapter("a", exodus1)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)

            viewModel.showInReader(exodus1)

            assertIs<ReaderLyricsPhase.Idle>(viewModel.state.value.phase)
            assertEquals(PlayButtonState.Disabled, viewModel.playButtonState)
        }

    @Test
    fun `Lyrics on a failed chapter hides Play, and leaving it for another chapter keeps Play hidden while pending`() =
        lyricsTest {
            coEvery { api.chapter("a", "GEN", "2") } throws IllegalStateException("offline")
            holdChapter("a", exodus1)
            val viewModel = viewModel()
            viewModel.openOn(genesis1)
            viewModel.onAction(Action.GoToAdjacentChapter(isNext = true))
            viewModel.followChapterRequests()
            assertIs<Media.Failed>(viewModel.active.media)
            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)

            viewModel.showInReader(exodus1)

            assertEquals(PlayButtonState.Hidden, viewModel.playButtonState)
        }

    private class Destination(
        val name: String,
        val audioId: String,
        val reference: BibleReference,
        val version: BibleVersion,
    )
}
