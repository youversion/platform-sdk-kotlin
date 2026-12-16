package com.youversion.platform.ui.views.audio

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.youversion.platform.core.di.PlatformKoinGraph
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ExoPlayerBibleAudioPlayerTests {
    private val player = mockk<Player>(relaxed = true)
    private val events = mutableListOf<String>()
    private val listener =
        object : BibleAudioPlayerListener {
            override fun onPlaying() {
                events += "playing"
            }

            override fun onPausedExternally() {
                events += "paused externally"
            }

            override fun onPositionChanged(positionMilliseconds: Long) {
                events += "position $positionMilliseconds"
            }

            override fun onCompleted() {
                events += "completed"
            }

            override fun onError() {
                events += "error"
            }
        }
    private val clip = BibleAudioClip("https://example.test/a.mp3", "mp3", 1_000, 5_000)

    @AfterTest
    fun tearDown() {
        PlatformKoinGraph.stop()
    }

    private fun audioPlayer(playedClip: BibleAudioClip = clip): ExoPlayerBibleAudioPlayer =
        ExoPlayerBibleAudioPlayer(player, playedClip, listener).also {
            it.start(playedClip.startMilliseconds, isSoundRequested = true)
        }

    private fun advanceMilliseconds(milliseconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))
    }

    @Test
    fun `start loads the clip's url at its start and plays`() {
        val mediaItem = slot<MediaItem>()
        every { player.setMediaItem(capture(mediaItem), any<Long>()) } returns Unit

        audioPlayer()

        verify { player.setMediaItem(any(), 1_000L) }
        verify { player.prepare() }
        verify { player.playWhenReady = true }
        assertEquals(
            "https://example.test/a.mp3",
            mediaItem.captured.localConfiguration
                ?.uri
                .toString(),
        )
        assertNull(mediaItem.captured.localConfiguration?.mimeType)
        assertEquals(0L, mediaItem.captured.clippingConfiguration.startPositionMs)
        assertEquals(5_000L, mediaItem.captured.clippingConfiguration.endPositionMs)
    }

    @Test
    fun `an hls clip is loaded as an HLS playlist`() {
        val mediaItem = slot<MediaItem>()
        every { player.setMediaItem(capture(mediaItem), any<Long>()) } returns Unit

        audioPlayer(clip.copy(url = "https://example.test/a.m3u8", format = "hls"))

        assertEquals(MimeTypes.APPLICATION_M3U8, mediaItem.captured.localConfiguration?.mimeType)
    }

    @Test
    fun `playing reports the position every 250 milliseconds until it pauses`() {
        val audio = audioPlayer()
        every { player.currentPosition } returnsMany listOf(1_000L, 1_250L, 1_500L)

        audio.onIsPlayingChanged(true)
        advanceMilliseconds(500)
        audio.onIsPlayingChanged(false)
        advanceMilliseconds(1_000)

        assertEquals(listOf("playing", "position 1000", "position 1250", "position 1500"), events)
    }

    @Test
    fun `playback stops at the clip end without waiting another 250 milliseconds`() {
        val audio = audioPlayer()
        every { player.currentPosition } returnsMany listOf(4_900L, 5_000L)

        audio.onIsPlayingChanged(true)
        advanceMilliseconds(100)

        assertEquals(listOf("playing", "position 4900", "completed"), events)
        verify { player.pause() }
    }

    @Test
    fun `playback completes once the position reaches the clip's end`() {
        val audio = audioPlayer()
        every { player.currentPosition } returns 4_985L

        audio.onIsPlayingChanged(true)
        advanceMilliseconds(1_000)

        assertEquals(listOf("playing", "completed"), events)
        verify { player.pause() }
    }

    @Test
    fun `playback that ends completes once`() {
        val audio = audioPlayer()

        audio.onPlaybackStateChanged(Player.STATE_ENDED)
        audio.onPlaybackStateChanged(Player.STATE_ENDED)
        audio.onIsPlayingChanged(true)

        assertEquals(listOf("completed"), events)
    }

    @Test
    fun `media shorter than the clip by more than 50 milliseconds is an error`() {
        val audio = audioPlayer()
        every { player.duration } returns 4_949L

        audio.onPlaybackStateChanged(Player.STATE_READY)

        assertEquals(listOf("error"), events)
    }

    @Test
    fun `media up to 50 milliseconds shorter than the clip ends the clip at the media's end`() {
        val audio = audioPlayer()
        every { player.duration } returns 4_950L
        every { player.currentPosition } returns 4_930L

        audio.onPlaybackStateChanged(Player.STATE_READY)
        audio.onPlaybackStateChanged(Player.STATE_READY)
        audio.onIsPlayingChanged(true)
        advanceMilliseconds(0)

        assertEquals(listOf("playing", "completed"), events)
    }

    @Test
    fun `an unknown media duration keeps the clip's end`() {
        val audio = audioPlayer()
        every { player.duration } returns C.TIME_UNSET
        every { player.currentPosition } returns 4_950L

        audio.onPlaybackStateChanged(Player.STATE_READY)
        audio.onIsPlayingChanged(true)
        advanceMilliseconds(0)

        assertEquals(listOf("playing", "position 4950"), events)
    }

    @Test
    fun `media that ends before the clip starts is an error`() {
        val audio = audioPlayer()
        every { player.duration } returns 900L

        audio.onPlaybackStateChanged(Player.STATE_READY)

        assertEquals(listOf("error"), events)
    }

    @Test
    fun `a zero media duration keeps the clip's end`() {
        val audio = audioPlayer()
        every { player.duration } returns 0L
        every { player.currentPosition } returns 4_950L

        audio.onPlaybackStateChanged(Player.STATE_READY)
        audio.onPlaybackStateChanged(Player.STATE_BUFFERING)
        audio.onIsPlayingChanged(true)
        advanceMilliseconds(0)

        assertEquals(listOf("playing", "position 4950"), events)
    }

    @Test
    fun `a phone call pauses externally while play when ready stays true`() {
        val audio = audioPlayer()

        audio.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS)

        assertEquals(listOf("paused externally"), events)
        verify { player.pause() }
    }

    @Test
    fun `losing audio focus or unplugging headphones pauses externally`() {
        val audio = audioPlayer()

        audio.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        audio.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)

        assertEquals(listOf("paused externally", "paused externally"), events)
    }

    @Test
    fun `a pause the app asked for is not external`() {
        val audio = audioPlayer()

        audio.pause()
        audio.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        audio.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)

        assertTrue(events.isEmpty())
        verify { player.pause() }
    }

    @Test
    fun `start at a position inside the clip loads there`() {
        ExoPlayerBibleAudioPlayer(player, clip, listener).start(3_000L, isSoundRequested = true)

        verify { player.setMediaItem(any(), 3_000L) }
        verify { player.playWhenReady = true }
    }

    @Test
    fun `start without sound prepares the clip and stays silent`() {
        ExoPlayerBibleAudioPlayer(player, clip, listener).start(1_000L, isSoundRequested = false)

        verify { player.prepare() }
        verify { player.playWhenReady = false }
        verify(exactly = 0) { player.playWhenReady = true }
    }

    @Test
    fun `seeking moves the player to the position`() {
        val audio = audioPlayer()

        audio.seekTo(2_500L)

        verify { player.seekTo(2_500L) }
    }

    @Test
    fun `resume plays from the kept position`() {
        val audio = audioPlayer()

        audio.resume()

        verify { player.play() }
    }

    @Test
    fun `a player error is reported once`() {
        val audio = audioPlayer()
        val error = PlaybackException("failed", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)

        audio.onPlayerError(error)
        audio.onPlayerError(error)

        assertEquals(listOf("error"), events)
    }

    @Test
    fun `release frees the player and silences its callbacks`() {
        val audio = audioPlayer()

        audio.release()
        audio.onIsPlayingChanged(true)
        audio.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        audio.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS)
        audio.onPlaybackStateChanged(Player.STATE_ENDED)
        advanceMilliseconds(1_000)

        verify { player.removeListener(audio) }
        verify { player.release() }
        assertTrue(events.isEmpty())
    }

    @Test
    fun `the factory builds a Media3 player for speech`() {
        val audio =
            ExoPlayerBibleAudioPlayerFactory(RuntimeEnvironment.getApplication())
                .create(clip, listener)

        assertIs<ExoPlayerBibleAudioPlayer>(audio)
        audio.release()
    }

    @Test
    fun `cards share one Media3 controller when Koin provides none`() {
        val context = RuntimeEnvironment.getApplication()

        assertSame(BibleAudioPlaybackController.current(context), BibleAudioPlaybackController.current(context))

        PlatformKoinGraph.start(emptyList())
        assertSame(BibleAudioPlaybackController.current(context), BibleAudioPlaybackController.current(context))
    }

    @Test
    fun `the reader's transport is the controller cards play through`() {
        val context = RuntimeEnvironment.getApplication()

        assertSame<BibleAudioTransport>(
            BibleAudioPlaybackController.current(context),
            BibleAudioTransport.current(context),
        )

        val provided = BibleAudioPlaybackController(FakeBibleAudioPlayerFactory())
        PlatformKoinGraph.start(listOf(module { single { provided } }))
        assertSame<BibleAudioTransport>(provided, BibleAudioTransport.current(context))
    }

    @Test
    fun `cards use the controller Koin provides`() {
        val provided = BibleAudioPlaybackController(FakeBibleAudioPlayerFactory())
        PlatformKoinGraph.start(listOf(module { single { provided } }))

        assertSame(provided, BibleAudioPlaybackController.current(RuntimeEnvironment.getApplication()))
    }
}
