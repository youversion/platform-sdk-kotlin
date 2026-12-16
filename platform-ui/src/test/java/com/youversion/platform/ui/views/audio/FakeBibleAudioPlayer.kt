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

    val isReleased: Boolean
        get() = "release" in calls

    override fun start() {
        calls += "start"
    }

    override fun pause() {
        calls += "pause"
    }

    override fun resume() {
        calls += "resume"
    }

    override fun release() {
        calls += "release"
    }
}
