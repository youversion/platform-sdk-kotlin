package com.youversion.platform.ui.views.audio

/** Records what a controller asks of each player and lets a test report playback back to it. */
internal class FakeBibleAudioPlayerFactory : BibleAudioPlayerFactory {
    val players = mutableListOf<FakeBibleAudioPlayer>()

    val latest: FakeBibleAudioPlayer
        get() = players.last()

    override fun create(
        clip: BibleAudioClip,
        listener: BibleAudioPlayerListener,
    ): BibleAudioPlayer = FakeBibleAudioPlayer(clip, listener).also { players += it }
}

internal class FakeBibleAudioPlayer(
    val clip: BibleAudioClip,
    val listener: BibleAudioPlayerListener,
) : BibleAudioPlayer {
    val calls = mutableListOf<String>()
    var startPositionMilliseconds: Long? = null
    var isSoundRequestedAtStart: Boolean? = null
    val seekPositions = mutableListOf<Long>()

    val isReleased: Boolean
        get() = "release" in calls

    override fun start(
        positionMilliseconds: Long,
        isSoundRequested: Boolean,
    ) {
        calls += "start"
        startPositionMilliseconds = positionMilliseconds
        isSoundRequestedAtStart = isSoundRequested
    }

    override fun pause() {
        calls += "pause"
    }

    override fun resume() {
        calls += "resume"
    }

    override fun seekTo(positionMilliseconds: Long) {
        calls += "seek"
        seekPositions += positionMilliseconds
    }

    override fun release() {
        calls += "release"
    }
}
