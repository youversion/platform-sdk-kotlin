package com.youversion.platform.ui.views.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BibleAudioPlaybackControllerTests {
    private val factory = FakeBibleAudioPlayerFactory()
    private val controller = BibleAudioPlaybackController(factory)
    private val clip = BibleAudioClip("https://example.test/a.mp3", "mp3", 1_000, 5_000)
    private val otherClip = BibleAudioClip("https://example.test/b.mp3", "mp3", 0, 2_000)
    private val callbacks = mutableListOf<String>()

    private val state: BibleAudioPlaybackController.State
        get() = controller.state.value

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
    fun `audio that starts reports it once with progress at zero`() {
        toggle()

        factory.latest.listener.onPlaying()
        factory.latest.listener.onPlaying()

        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
        assertEquals(0f, state.progress)
        assertEquals(1_000, state.positionMilliseconds)
        assertEquals(listOf("card-a started"), callbacks)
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
    fun `pausing keeps the position and reports a stop`() {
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
    fun `playing a paused clip resumes the same player from its position`() {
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
    }

    @Test
    fun `pausing again before resumed audio plays keeps it paused without another stop`() {
        toggle()
        factory.latest.listener.onPlaying()
        toggle()
        toggle()

        toggle()

        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
        assertEquals(listOf("start", "pause", "resume", "pause"), factory.latest.calls)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
    }

    @Test
    fun `a clip that plays to its end resets to idle and reports completion`() {
        toggle()
        factory.latest.listener.onPlaying()

        factory.latest.listener.onCompleted()

        assertEquals(BibleAudioPlaybackController.State(), state)
        assertTrue(factory.latest.isReleased)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
    }

    @Test
    fun `a clip that ends before it plays reports completion without a stop`() {
        toggle()

        factory.latest.listener.onCompleted()

        assertEquals(BibleAudioPlaybackPhase.Idle, state.phase)
        assertTrue(callbacks.isEmpty())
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
    fun `tapping before audio starts cancels it without a stop`() {
        toggle()

        toggle()

        assertEquals(BibleAudioPlaybackController.State(), state)
        assertTrue(factory.latest.isReleased)
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `another card's clip stops the playing one first`() {
        toggle()
        val first = factory.latest
        first.listener.onPlaying()

        toggle(ownerId = "card-b", playedClip = otherClip)

        assertTrue(first.isReleased)
        assertEquals("card-b", state.activeOwnerId)
        assertEquals(BibleAudioPlaybackPhase.Preparing, state.phase)
        assertEquals(otherClip, factory.latest.clip)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
    }

    @Test
    fun `another card's clip stops a paused one without a second stop callback`() {
        toggle()
        factory.latest.listener.onPlaying()
        toggle()

        toggle(ownerId = "card-b", playedClip = otherClip)

        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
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
    fun `stopping a card stops only its own clip`() {
        toggle()
        factory.latest.listener.onPlaying()

        controller.stop(ownerId = "card-b")
        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)

        controller.stop(ownerId = "card-a")
        assertEquals(BibleAudioPlaybackController.State(), state)
        assertTrue(factory.latest.isReleased)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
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

        assertEquals(BibleAudioPlaybackController.State(), state)
        assertTrue(factory.players.isEmpty())
    }

    @Test
    fun `audio paused by another app or unplugged headphones pauses like a tap`() {
        toggle()
        factory.latest.listener.onPlaying()
        factory.latest.listener.onPositionChanged(3_000)

        factory.latest.listener.onPausedExternally()
        factory.latest.listener.onPausedExternally()

        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
        assertEquals(3_000, state.positionMilliseconds)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
    }

    @Test
    fun `an error after audio started resets to idle and reports a stop`() {
        toggle()
        factory.latest.listener.onPlaying()

        factory.latest.listener.onError()

        assertEquals(BibleAudioPlaybackController.State(), state)
        assertTrue(factory.latest.isReleased)
        assertEquals(listOf("card-a started", "card-a stopped"), callbacks)
    }

    @Test
    fun `an error before audio started resets to idle without a stop`() {
        toggle()

        factory.latest.listener.onError()

        assertEquals(BibleAudioPlaybackController.State(), state)
        assertTrue(factory.latest.isReleased)
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `missing callbacks are allowed`() {
        controller.toggle(clip, "card-a", "scope-1", onStarted = null, onStopped = null)
        factory.latest.listener.onPlaying()

        controller.toggle(clip, "card-a", "scope-1", onStarted = null, onStopped = null)

        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
    }
}
