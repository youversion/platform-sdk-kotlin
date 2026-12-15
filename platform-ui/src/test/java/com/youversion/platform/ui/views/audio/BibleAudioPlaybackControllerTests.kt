package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackEvent.Type
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleAudioPlaybackControllerTests {
    private val factory = FakeBibleAudioPlayerFactory()
    private val controller = BibleAudioPlaybackController(factory)
    private val clip = BibleAudioClip("https://example.test/a.mp3", "mp3", 1_000, 5_000)
    private val otherClip = BibleAudioClip("https://example.test/b.mp3", "mp3", 0, 2_000)
    private val callbacks = mutableListOf<String>()
    private val recording =
        BibleAudioChapterRecording(
            id = "niv",
            title = "NIV",
            isDramatized = false,
            copyright = null,
            reference = BibleReference(111, "GEN", 1),
            clip = clip,
            verses = emptyList(),
        )

    private val state: BibleAudioTransport.State
        get() = controller.state.value

    private fun TestScope.recordEvents(): List<BibleAudioPlaybackEvent> {
        val events = mutableListOf<BibleAudioPlaybackEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.events.toList(events) }
        return events
    }

    private fun toggle(
        ownerId: String = "card-a",
        scopeId: String = "scope-1",
        playedClip: BibleAudioClip = clip,
        onStarted: () -> Unit = { callbacks += "$ownerId started" },
        onStopped: () -> Unit = { callbacks += "$ownerId stopped" },
    ) {
        controller.toggle(playedClip, ownerId, scopeId, onStarted, onStopped)
    }

    @Test
    fun `playing a clip prepares a player from the clip's start`() {
        toggle()

        assertEquals("card-a", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
        assertTrue(state.isPlaybackRequested)
        assertNull(state.progress)
        assertEquals(clip, factory.latest.clip)
        assertEquals(listOf("start"), factory.latest.calls)
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `audio that starts reports it once with progress at zero`() =
        runTest {
            val events = recordEvents()
            toggle()

            factory.latest.listener.onPlaying()
            factory.latest.listener.onPlaying()

            assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
            assertEquals(0f, state.progress)
            assertEquals(1_000, state.positionMilliseconds)
            assertEquals(listOf("card-a started"), callbacks)
            assertEquals(listOf(BibleAudioPlaybackEvent("card-a", Type.Started)), events)
        }

    @Test
    fun `replacing callbacks leaves playback playing and the next stop uses the new one`() {
        toggle(onStopped = { callbacks += "old stopped" })
        factory.latest.listener.onPlaying()

        controller.replaceCallbacks(
            ownerId = "card-a",
            onStarted = { callbacks += "new started" },
            onStopped = { callbacks += "new stopped" },
        )
        factory.latest.listener.onCompleted()

        assertEquals(BibleAudioPlaybackPhase.Idle, state.phase)
        assertEquals(listOf("card-a started", "new stopped"), callbacks)
    }

    @Test
    fun `progress follows the position within the clip`() {
        toggle()
        factory.latest.listener.onPlaying()

        factory.latest.listener.onPositionChanged(2_000)
        assertEquals(0.25f, state.progress)
        assertEquals(2_000, state.positionMilliseconds)

        factory.latest.listener.onPositionChanged(500)
        assertEquals(0f, state.progress)
        assertEquals(1_000, state.positionMilliseconds)

        factory.latest.listener.onPositionChanged(9_000)
        assertEquals(1f, state.progress)
        assertEquals(5_000, state.positionMilliseconds)
    }

    @Test
    fun `position before audio starts is ignored`() {
        toggle()

        factory.latest.listener.onPositionChanged(2_000)

        assertNull(state.progress)
    }

    @Test
    fun `pausing keeps the position and reports a stop`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()
            factory.latest.listener.onPositionChanged(3_000)

            toggle()

            assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
            assertFalse(state.isPlaybackRequested)
            assertEquals("card-a", state.activeOwnerId)
            assertEquals(0.5f, state.progress)
            assertEquals(3_000, state.positionMilliseconds)
            assertEquals(listOf("start", "pause"), factory.latest.calls)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Paused), events.map { it.type })
        }

    @Test
    fun `position while paused is ignored`() {
        toggle()
        factory.latest.listener.onPlaying()
        factory.latest.listener.onPositionChanged(3_000)
        toggle()

        factory.latest.listener.onPositionChanged(4_000)

        assertEquals(3_000, state.positionMilliseconds)
    }

    @Test
    fun `playing a paused clip resumes the same player from its position`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()
            factory.latest.listener.onPositionChanged(3_000)
            toggle()

            toggle(onStarted = { callbacks += "resumed callback" })

            assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
            assertEquals(1, factory.players.size)
            assertEquals(listOf("start", "pause", "resume"), factory.latest.calls)

            factory.latest.listener.onPlaying()

            assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
            assertEquals(3_000, state.positionMilliseconds)
            assertEquals(listOf("card-a started", "card-a stopped", "resumed callback"), callbacks)
            assertEquals(listOf(Type.Started, Type.Paused, Type.Resumed), events.map { it.type })
        }

    @Test
    fun `pausing again before resumed audio plays keeps it paused without another stop`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()
            toggle()
            toggle()

            toggle()

            assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
            assertEquals(listOf("start", "pause", "resume", "pause"), factory.latest.calls)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Paused), events.map { it.type })
        }

    @Test
    fun `a clip that plays to its end resets to idle and reports completion`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()

            factory.latest.listener.onCompleted()

            assertEquals(BibleAudioTransport.State(), state)
            assertTrue(factory.latest.isReleased)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Completed), events.map { it.type })
        }

    @Test
    fun `a clip that ends before it plays reports completion without a stop`() =
        runTest {
            val events = recordEvents()
            toggle()

            factory.latest.listener.onCompleted()

            assertEquals(BibleAudioPlaybackPhase.Idle, state.phase)
            assertTrue(callbacks.isEmpty())
            assertEquals(listOf(Type.Completed), events.map { it.type })
        }

    @Test
    fun `playing again after completion starts from the clip's start`() {
        toggle()
        factory.latest.listener.onPlaying()
        factory.latest.listener.onCompleted()

        toggle()

        assertEquals(2, factory.players.size)
        assertEquals(listOf("start"), factory.latest.calls)
    }

    @Test
    fun `tapping before audio starts cancels it without a stop`() =
        runTest {
            val events = recordEvents()
            toggle()

            toggle()

            assertEquals(BibleAudioTransport.State(), state)
            assertTrue(factory.latest.isReleased)
            assertTrue(callbacks.isEmpty())
            assertTrue(events.isEmpty())
        }

    @Test
    fun `another card's clip stops the playing one first`() =
        runTest {
            val events = recordEvents()
            toggle()
            val first = factory.latest
            first.listener.onPlaying()

            toggle(ownerId = "card-b", playedClip = otherClip)

            assertTrue(first.isReleased)
            assertEquals("card-b", state.activeOwnerId)
            assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
            assertEquals(otherClip, factory.latest.clip)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(
                listOf(
                    BibleAudioPlaybackEvent("card-a", Type.Started),
                    BibleAudioPlaybackEvent("card-a", Type.Stopped),
                ),
                events,
            )
        }

    @Test
    fun `another card's clip stops a paused one without a second stop callback`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()
            toggle()

            toggle(ownerId = "card-b", playedClip = otherClip)

            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Paused, Type.Stopped), events.map { it.type })
        }

    @Test
    fun `a stopped card's callback that starts audio keeps it instead of the card that took over`() {
        toggle(onStopped = { toggle(ownerId = "card-c", playedClip = otherClip) })
        factory.latest.listener.onPlaying()

        toggle(ownerId = "card-b")

        assertEquals("card-c", state.activeOwnerId)
        assertEquals(otherClip, factory.latest.clip)
        assertEquals(2, factory.players.size)
    }

    @Test
    fun `the same card with a new clip plays the new clip from its start`() {
        toggle()
        val first = factory.latest
        first.listener.onPlaying()

        toggle(playedClip = otherClip)

        assertTrue(first.isReleased)
        assertEquals(otherClip, factory.latest.clip)
        assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
    }

    @Test
    fun `callbacks from a replaced player are ignored`() {
        toggle()
        val first = factory.latest
        first.listener.onPlaying()
        toggle(ownerId = "card-b", playedClip = otherClip)
        callbacks.clear()

        first.listener.onPlaying()
        first.listener.onPositionChanged(3_000)
        first.listener.onPausedExternally()
        first.listener.onCompleted()
        first.listener.onError()

        assertEquals("card-b", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `stopping a card stops only its own clip`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()

            controller.stop(ownerId = "card-b")
            assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)

            controller.stop(ownerId = "card-a")
            assertEquals(BibleAudioTransport.State(), state)
            assertTrue(factory.latest.isReleased)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Stopped), events.map { it.type })
        }

    @Test
    fun `stopping a scope stops only a clip started in it`() {
        toggle(scopeId = "scope-1")
        factory.latest.listener.onPlaying()

        controller.stopScope(scopeId = "scope-2")
        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)

        controller.stopScope(scopeId = "scope-1")
        assertEquals(BibleAudioPlaybackPhase.Idle, state.phase)
    }

    @Test
    fun `stopping with nothing playing does nothing`() {
        controller.stop(ownerId = "card-a")
        controller.stopScope(scopeId = "scope-1")

        assertEquals(BibleAudioTransport.State(), state)
        assertTrue(factory.players.isEmpty())
    }

    @Test
    fun `audio paused by another app or unplugged headphones pauses like a tap`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()
            factory.latest.listener.onPositionChanged(3_000)

            factory.latest.listener.onPausedExternally()
            factory.latest.listener.onPausedExternally()

            assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
            assertEquals(3_000, state.positionMilliseconds)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Paused), events.map { it.type })
        }

    @Test
    fun `an error after audio started resets to idle and reports a stop`() =
        runTest {
            val events = recordEvents()
            toggle()
            factory.latest.listener.onPlaying()

            factory.latest.listener.onError()

            assertEquals(BibleAudioTransport.State(), state)
            assertTrue(factory.latest.isReleased)
            assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
            assertEquals(listOf(Type.Started, Type.Stopped), events.map { it.type })
        }

    @Test
    fun `an error before audio started resets to idle without a stop`() =
        runTest {
            val events = recordEvents()
            toggle()

            factory.latest.listener.onError()

            assertEquals(BibleAudioTransport.State(), state)
            assertTrue(factory.latest.isReleased)
            assertTrue(callbacks.isEmpty())
            assertTrue(events.isEmpty())
        }

    @Test
    fun `missing callbacks are allowed`() {
        controller.toggle(clip, "card-a", "scope-1", onStarted = null, onStopped = null)
        factory.latest.listener.onPlaying()

        controller.toggle(clip, "card-a", "scope-1", onStarted = null, onStopped = null)

        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
    }

    private fun play(
        positionMilliseconds: Long = 1_000,
        isSoundRequested: Boolean = true,
        ownerId: String = "reader",
    ) {
        controller.play(recording, positionMilliseconds, isSoundRequested, ownerId, "reader-scope") {
            callbacks += "$ownerId completed"
        }
    }

    @Test
    fun `play loads the recording at the position inside its span`() {
        play(positionMilliseconds = 3_000)

        assertEquals(BibleAudioTransport.State("reader", BibleAudioPlaybackPhase.Preparing, 0.5f, 3_000), state)
        assertEquals(clip, factory.latest.clip)
        assertEquals(3_000, factory.latest.startPositionMilliseconds)
        assertEquals(true, factory.latest.isSoundRequestedAtStart)
    }

    @Test
    fun `play keeps a position outside the span at its edge`() {
        play(positionMilliseconds = 0)
        assertEquals(1_000, factory.latest.startPositionMilliseconds)

        play(positionMilliseconds = 9_000)
        assertEquals(5_000, factory.latest.startPositionMilliseconds)
    }

    @Test
    fun `play without sound prepares paused and a late ready stays silent`() =
        runTest {
            val events = recordEvents()
            play(isSoundRequested = false)

            factory.latest.listener.onPlaying()

            assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
            assertFalse(state.isPlaybackRequested)
            assertEquals(false, factory.latest.isSoundRequestedAtStart)
            assertEquals(listOf("start", "pause"), factory.latest.calls)
            assertTrue(events.isEmpty())
        }

    @Test
    fun `pausing before the audio starts keeps it silent when it becomes ready`() =
        runTest {
            val events = recordEvents()
            play()

            controller.pause("reader")
            factory.latest.listener.onPlaying()

            assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
            assertEquals("reader", state.activeOwnerId)
            assertEquals(listOf("start", "pause", "pause"), factory.latest.calls)
            assertTrue(events.isEmpty())
        }

    @Test
    fun `resuming audio paused before it started plays it`() =
        runTest {
            val events = recordEvents()
            play()
            controller.pause("reader")

            controller.resume("reader")
            factory.latest.listener.onPlaying()

            assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
            assertEquals(listOf("start", "pause", "resume"), factory.latest.calls)
            assertEquals(listOf(BibleAudioPlaybackEvent("reader", Type.Started)), events)
        }

    @Test
    fun `seeking while playing moves the position and keeps playing`() {
        play()
        factory.latest.listener.onPlaying()

        controller.seek("reader", 4_000)

        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
        assertEquals(4_000, state.positionMilliseconds)
        assertEquals(0.75f, state.progress)
        assertEquals(listOf(4_000L), factory.latest.seekPositions)
    }

    @Test
    fun `seeking while paused moves the position and stays silent`() {
        play()
        factory.latest.listener.onPlaying()
        controller.pause("reader")

        controller.seek("reader", 9_000)

        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
        assertEquals(5_000, state.positionMilliseconds)
        assertEquals(listOf("start", "pause", "seek"), factory.latest.calls)
    }

    @Test
    fun `pause, resume, and seek do nothing for another owner`() {
        toggle()
        factory.latest.listener.onPlaying()

        controller.pause("reader")
        controller.seek("reader", 2_000)
        controller.resume("reader")

        assertEquals("card-a", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
        assertEquals(listOf("start"), factory.latest.calls)
    }

    @Test
    fun `reader play stops a playing card`() {
        toggle()
        val card = factory.latest
        card.listener.onPlaying()

        play()

        assertTrue(card.isReleased)
        assertEquals("reader", state.activeOwnerId)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
    }

    @Test
    fun `a card that starts before the reader's audio plays takes the player`() {
        play()
        val reader = factory.latest

        toggle()
        reader.listener.onPlaying()
        reader.listener.onCompleted()

        assertTrue(reader.isReleased)
        assertEquals("card-a", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `card play stops the reader and stopping the reader afterwards leaves the card playing`() {
        play()
        factory.latest.listener.onPlaying()
        toggle()
        factory.latest.listener.onPlaying()

        controller.stop("reader")

        assertEquals("card-a", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
        assertFalse(factory.latest.isReleased)
    }

    @Test
    fun `audio that plays to its end calls the completion callback once`() {
        play()
        val reader = factory.latest
        reader.listener.onPlaying()

        reader.listener.onCompleted()
        reader.listener.onCompleted()

        assertEquals(BibleAudioTransport.State(), state)
        assertEquals(listOf("reader completed"), callbacks)
    }

    @Test
    fun `audio that ends while paused does not call the completion callback`() {
        play()
        val reader = factory.latest
        reader.listener.onPlaying()
        controller.pause("reader")

        reader.listener.onCompleted()

        assertTrue(callbacks.isEmpty())
        assertTrue(reader.isReleased)
        assertEquals(1, factory.players.size)
        assertEquals("reader", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
    }

    @Test
    fun `play after a paused ending starts a new player and does not finish the chapter`() {
        play(positionMilliseconds = 4_000)
        val finished = factory.latest
        finished.listener.onPlaying()
        controller.pause("reader")
        finished.listener.onCompleted()

        controller.resume("reader")

        val restarted = factory.latest
        assertTrue(finished != restarted)
        assertEquals(true, restarted.isSoundRequestedAtStart)
        assertEquals(4_000, restarted.startPositionMilliseconds)
        assertTrue(callbacks.isEmpty())
        assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
    }

    @Test
    fun `a seek after a paused ending prepares a paused player at the new position`() {
        play()
        val finished = factory.latest
        finished.listener.onPlaying()
        controller.pause("reader")
        finished.listener.onCompleted()

        controller.seek("reader", 2_000)

        val restarted = factory.latest
        assertEquals(false, restarted.isSoundRequestedAtStart)
        assertEquals(2_000, restarted.startPositionMilliseconds)
        assertEquals(2_000, state.positionMilliseconds)
        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `audio stopped before its end does not call the completion callback`() {
        play()
        val reader = factory.latest
        reader.listener.onPlaying()

        controller.stop("reader")
        reader.listener.onCompleted()

        assertTrue(callbacks.isEmpty())
    }
}
