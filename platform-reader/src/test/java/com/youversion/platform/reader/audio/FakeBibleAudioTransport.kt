package com.youversion.platform.reader.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.ui.views.audio.BibleAudioChapterRecording
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackPhase
import com.youversion.platform.ui.views.audio.BibleAudioTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A transport that plays nothing and keeps the shared transport's one-owner rules. */
internal class FakeBibleAudioTransport : BibleAudioTransport {
    private val mutableState = MutableStateFlow(BibleAudioTransport.State())
    private var onCompleted: (() -> Unit)? = null

    override val state: StateFlow<BibleAudioTransport.State> = mutableState

    /** Every `play` call, in order. */
    val plays = mutableListOf<Play>()

    /** Every position a `seek` call asked for, in order, whichever owner asked. */
    val seeks = mutableListOf<Long>()

    /** The callback the current recording would call at its end, kept so a test can call a stale one. */
    val completion: (() -> Unit)?
        get() = onCompleted

    /** Whether any owner's audio can be heard. */
    val isAudible: Boolean
        get() = mutableState.value.phase == BibleAudioPlaybackPhase.Playing

    override fun play(
        recording: BibleAudioChapterRecording,
        positionMilliseconds: Long,
        isSoundRequested: Boolean,
        ownerId: String,
        scopeId: String,
        onCompleted: () -> Unit,
    ) {
        val position = positionMilliseconds.coerceIn(recording.startMilliseconds, recording.endMilliseconds)
        plays += Play(recording.id, recording.reference, position, isSoundRequested, Thread.currentThread())
        this.onCompleted = onCompleted
        val phase = if (isSoundRequested) BibleAudioPlaybackPhase.Playing else BibleAudioPlaybackPhase.Paused
        mutableState.value = BibleAudioTransport.State(ownerId, phase, null, position)
    }

    /** Pauses whoever is playing, as headphones unplugged or audio focus lost would. */
    fun pauseExternally() {
        val current = mutableState.value
        if (!current.isPlaybackRequested) return
        mutableState.value = current.with(phase = BibleAudioPlaybackPhase.Paused)
    }

    override fun pause(ownerId: String) {
        val current = mutableState.value
        if (current.activeOwnerId != ownerId || !current.isPlaybackRequested) return
        mutableState.value = current.with(phase = BibleAudioPlaybackPhase.Paused)
    }

    override fun resume(ownerId: String) {
        val current = mutableState.value
        if (current.activeOwnerId != ownerId || current.phase != BibleAudioPlaybackPhase.Paused) return
        mutableState.value = current.with(phase = BibleAudioPlaybackPhase.Playing)
    }

    override fun seek(
        ownerId: String,
        positionMilliseconds: Long,
    ) {
        seeks += positionMilliseconds
        val current = mutableState.value
        if (current.activeOwnerId != ownerId) return
        mutableState.value = current.with(positionMilliseconds = positionMilliseconds)
    }

    override fun stop(ownerId: String) {
        if (mutableState.value.activeOwnerId != ownerId) return
        onCompleted = null
        mutableState.value = BibleAudioTransport.State()
    }

    /** Plays a card's audio, which stops any other owner's. */
    fun playCard(cardOwnerId: String) {
        onCompleted = null
        mutableState.value = BibleAudioTransport.State(cardOwnerId, BibleAudioPlaybackPhase.Playing, 0f, 0)
    }

    /** Reports that the playing audio reached [positionMilliseconds]. */
    fun tick(positionMilliseconds: Long) {
        mutableState.value = mutableState.value.with(positionMilliseconds = positionMilliseconds)
    }

    /** Plays the current recording to its end, including when it is paused, and tells the owner. */
    fun complete() {
        val completed = onCompleted
        onCompleted = null
        mutableState.value = BibleAudioTransport.State()
        completed?.invoke()
    }

    private fun BibleAudioTransport.State.with(
        phase: BibleAudioPlaybackPhase = this.phase,
        positionMilliseconds: Long? = this.positionMilliseconds,
    ): BibleAudioTransport.State = BibleAudioTransport.State(activeOwnerId, phase, progress, positionMilliseconds)

    /** One `play` call. */
    data class Play(
        val recordingId: String,
        val reference: BibleReference,
        val positionMilliseconds: Long,
        val isSoundRequested: Boolean,
        val thread: Thread,
    )
}
