package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * The recordings found so far that play a chapter or passage, in preference order.
 *
 * @property recordings The eligible recordings, the preferred one first.
 * @property isSettled Whether every candidate recording has been tried, so no more will be added.
 */
@PlatformInternalApi
public class BibleAudioChapterRecordings internal constructor(
    public val recordings: List<BibleAudioChapterRecording>,
    public val isSettled: Boolean,
) {
    /** The recording to play, or `null` when none plays the passage. */
    public val preferred: BibleAudioChapterRecording?
        get() = recordings.firstOrNull()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleAudioChapterRecordings) return false
        return recordings == other.recordings && isSettled == other.isSettled
    }

    override fun hashCode(): Int = 31 * recordings.hashCode() + isSettled.hashCode()

    override fun toString(): String = "BibleAudioChapterRecordings(recordings=$recordings, isSettled=$isSettled)"
}

/**
 * Finds the recordings that play a whole chapter or a passage through the Audio Bibles catalog and chapter routes.
 *
 * @param coverageDispatcher Where the catalog, the selection, and each recording's coverage are worked out, off the
 *     main thread.
 */
@PlatformInternalApi
public class BibleAudioChapterLoader(
    private val audioBiblesApi: AudioBiblesApi,
    private val coverageDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /**
     * The recordings that play [reference], as they are found.
     *
     * The whole catalog for the reference's version is fetched first, in the server's order. [selection], when set,
     * sees [reference] and that catalog, and chooses and orders the candidates as it does for a `BibleCard`. The
     * recording with [preferredId] is tried first when it is still a candidate. A whole chapter may be untimed; a
     * passage needs timings that cover it exactly.
     *
     * Every candidate's chapter is requested at once. The first emission comes as soon as the preferred recording is
     * known, while later requests may still be held, and each later emission adds recordings after it without
     * changing it. The last emission is settled. A reference no recording plays emits one settled, empty value.
     *
     * @throws IllegalStateException if the catalog repeats a page token.
     * @throws com.youversion.platform.core.api.YouVersionNetworkException if a catalog page cannot be fetched.
     */
    public fun recordings(
        reference: BibleReference,
        selection: AudioBibleSelection?,
        preferredId: String?,
    ): Flow<BibleAudioChapterRecordings> =
        channelFlow {
            val catalog = BibleAudioSource.catalog(reference.versionId, audioBiblesApi)
            val listed = selection?.let { BibleAudioSource.selectedEntries(reference, catalog, it) } ?: catalog
            val candidates =
                listed
                    .filter { reference.verseStart == null || it.hasTimings }
                    .sortedByDescending { it.id == preferredId }
            if (candidates.isEmpty()) {
                send(BibleAudioChapterRecordings(emptyList(), isSettled = true))
                return@channelFlow
            }
            val resolutions = Channel<Pair<Int, BibleAudioChapterRecording?>>(Channel.UNLIMITED)
            candidates.forEachIndexed { index, entry ->
                launch { resolutions.send(index to recording(reference, entry)) }
            }
            val isResolved = BooleanArray(candidates.size)
            val eligible = arrayOfNulls<BibleAudioChapterRecording>(candidates.size)
            var sent: BibleAudioChapterRecordings? = null
            repeat(candidates.size) { count ->
                val (index, recording) = resolutions.receive()
                isResolved[index] = true
                eligible[index] = recording
                val resolvedPrefix = isResolved.indexOfFirst { !it }.takeIf { it >= 0 } ?: candidates.size
                val isPreferredKnown = eligible.take(resolvedPrefix).any { it != null }
                val found =
                    BibleAudioChapterRecordings(
                        eligible.filterNotNull(),
                        isSettled =
                            count == candidates.lastIndex,
                    )
                if ((isPreferredKnown || found.isSettled) && found != sent) {
                    send(found)
                    sent = found
                }
            }
        }.flowOn(coverageDispatcher)

    private suspend fun recording(
        reference: BibleReference,
        entry: AudioBible,
    ): BibleAudioChapterRecording? {
        val coverage = BibleAudioSource.coverage(reference, entry, audioBiblesApi) ?: return null
        return BibleAudioChapterRecording(
            id = entry.id,
            title = entry.title,
            isDramatized = entry.isDramatized,
            copyright = entry.copyright,
            reference = reference,
            clip = coverage.clip,
            verses = coverage.verses,
        )
    }
}
