package com.youversion.platform.ui.views.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Receives what a [BibleAudioPlayer] does, on the main thread. */
internal interface BibleAudioPlayerListener {
    /** Audio started or resumed playing. */
    fun onPlaying()

    /** Playback paused without being asked, as when another app takes audio focus or headphones are unplugged. */
    fun onPausedExternally()

    /** Playback reached [positionMilliseconds] in the chapter audio. */
    fun onPositionChanged(positionMilliseconds: Long)

    /** Playback reached the end of the clip. */
    fun onCompleted()

    /** The audio could not be played, or does not cover the clip. */
    fun onError()
}

/** Plays one [BibleAudioClip]. Call every function on the main thread. */
internal interface BibleAudioPlayer {
    /**
     * Loads the clip at [positionMilliseconds] in the chapter audio, and plays it when [isSoundRequested].
     *
     * Prepared without sound, the player stays silent until [resume].
     */
    fun start(
        positionMilliseconds: Long,
        isSoundRequested: Boolean,
    )

    /** Pauses, keeping the position. */
    fun pause()

    /** Plays on from the position where [pause] stopped. */
    fun resume()

    /** Moves to [positionMilliseconds] in the chapter audio, playing or paused as before. */
    fun seekTo(positionMilliseconds: Long)

    /** Stops playback and frees the player. The player is not used again. */
    fun release()
}

/** Creates a [BibleAudioPlayer] for each clip played. */
internal fun interface BibleAudioPlayerFactory {
    /** Creates a player for [clip] that reports to [listener]. */
    fun create(
        clip: BibleAudioClip,
        listener: BibleAudioPlayerListener,
    ): BibleAudioPlayer
}

/** Creates [ExoPlayerBibleAudioPlayer]s with [context], which outlives every player, such as the application. */
internal class ExoPlayerBibleAudioPlayerFactory(
    private val context: Context,
) : BibleAudioPlayerFactory {
    override fun create(
        clip: BibleAudioClip,
        listener: BibleAudioPlayerListener,
    ): BibleAudioPlayer {
        val player =
            ExoPlayer
                .Builder(context)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                        .build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .build()
        return ExoPlayerBibleAudioPlayer(player, clip, listener)
    }
}

/**
 * Plays a [BibleAudioClip] with Media3, from a position inside it to its end in the chapter audio.
 *
 * The media ends at the clip's end, so playback stops there even when the main thread is busy. While audio is
 * playing, the position is reported from player events and a poll of at most 250 milliseconds. The next poll arrives
 * sooner when the clip end is closer than that.
 * Media3 requests audio focus and pauses when headphones are unplugged. A phone call suppresses playback while
 * leaving play-when-ready set. Each of those reports [BibleAudioPlayerListener.onPausedExternally].
 */
internal class ExoPlayerBibleAudioPlayer(
    private val player: Player,
    private val clip: BibleAudioClip,
    private val listener: BibleAudioPlayerListener,
) : BibleAudioPlayer,
    Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private val ticker =
        object : Runnable {
            override fun run() {
                val positionMilliseconds = player.currentPosition
                reportPosition(positionMilliseconds)
                if (!hasFinished) handler.postDelayed(this, pollDelayMilliseconds(positionMilliseconds))
            }
        }
    private var effectiveEndMilliseconds = clip.endMilliseconds
    private var hasCheckedMediaLength = false
    private var hasFinished = false

    override fun start(
        positionMilliseconds: Long,
        isSoundRequested: Boolean,
    ) {
        player.addListener(this)
        val mediaItem =
            MediaItem
                .Builder()
                .setUri(clip.url)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration
                        .Builder()
                        .setEndPositionMs(clip.endMilliseconds)
                        .build(),
                ).apply { if (clip.format == HLS_FORMAT) setMimeType(MimeTypes.APPLICATION_M3U8) }
                .build()
        player.setMediaItem(mediaItem, positionMilliseconds)
        player.prepare()
        player.playWhenReady = isSoundRequested
    }

    override fun pause() {
        handler.removeCallbacks(ticker)
        player.pause()
    }

    override fun resume() {
        player.play()
    }

    override fun seekTo(positionMilliseconds: Long) {
        player.seekTo(positionMilliseconds)
    }

    override fun release() {
        hasFinished = true
        handler.removeCallbacks(ticker)
        player.removeListener(this)
        player.release()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_READY -> checkMediaLength()
            Player.STATE_ENDED -> finish()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (hasFinished) return
        if (isPlaying) {
            listener.onPlaying()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        } else {
            handler.removeCallbacks(ticker)
        }
    }

    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        val isExternalPause =
            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
        if (!playWhenReady && isExternalPause && !hasFinished) {
            handler.removeCallbacks(ticker)
            listener.onPausedExternally()
        }
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        val isPausedByAPhoneCall =
            playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
        if (isPausedByAPhoneCall && !hasFinished) {
            handler.removeCallbacks(ticker)
            player.pause()
            listener.onPausedExternally()
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        fail()
    }

    private fun checkMediaLength() {
        if (hasCheckedMediaLength) return
        hasCheckedMediaLength = true
        val mediaDurationMilliseconds = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        if (mediaDurationMilliseconds != null) {
            if (clip.endMilliseconds > mediaDurationMilliseconds + BibleAudioClip.DURATION_TOLERANCE_MILLISECONDS) {
                fail()
                return
            }
            effectiveEndMilliseconds = minOf(clip.endMilliseconds, mediaDurationMilliseconds)
        }
        if (effectiveEndMilliseconds <= clip.startMilliseconds) fail()
    }

    private fun pollDelayMilliseconds(positionMilliseconds: Long): Long {
        val remainingMilliseconds = effectiveEndMilliseconds - positionMilliseconds
        return remainingMilliseconds.coerceIn(1L, POSITION_INTERVAL_MILLISECONDS)
    }

    private fun reportPosition(positionMilliseconds: Long) {
        if (positionMilliseconds >= effectiveEndMilliseconds - END_TOLERANCE_MILLISECONDS) {
            finish()
        } else {
            listener.onPositionChanged(positionMilliseconds)
        }
    }

    private fun finish() {
        if (hasFinished) return
        hasFinished = true
        handler.removeCallbacks(ticker)
        player.pause()
        listener.onCompleted()
    }

    private fun fail() {
        if (hasFinished) return
        hasFinished = true
        handler.removeCallbacks(ticker)
        listener.onError()
    }

    private companion object {
        const val HLS_FORMAT = "hls"
        const val POSITION_INTERVAL_MILLISECONDS = 250L
        const val END_TOLERANCE_MILLISECONDS = 20L
    }
}
