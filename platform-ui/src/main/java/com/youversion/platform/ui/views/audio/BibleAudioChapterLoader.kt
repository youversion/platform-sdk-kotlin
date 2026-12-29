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
 * @property hasLookupFailure Whether at least one candidate chapter request failed rather than returning unavailable.
 */
@PlatformInternalApi
public class BibleAudioChapterRecordings internal constructor(
    public val recordings: List<BibleAudioChapterRecording>,
    public val isSettled: Boolean,
    public val hasLookupFailure: Boolean = false,
) {
    /** The recording to play, or `null` when none plays the passage. */
    public val preferred: BibleAudioChapterRecording?
        get() = recordings.firstOrNull()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleAudioChapterRecordings) return false
        return recordings == other.recordings &&
            isSettled == other.isSettled &&
            hasLookupFailure == other.hasLookupFailure
    }

    override fun hashCode(): Int {
        var result = recordings.hashCode()
        result = 31 * result + isSettled.hashCode()
        result = 31 * result + hasLookupFailure.hashCode()
        return result
    }

    override fun toString(): String =
        "BibleAudioChapterRecordings(recordings=$recordings, isSettled=$isSettled, hasLookupFailure=$hasLookupFailure)"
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
     * sees [reference] and that catalog, and chooses and orders the candidates as it does for a `BibleCard`. A
     * whole chapter may be untimed; a passage needs timings that cover it exactly.
     *
     * Among the candidates left, preference order depends on [isPreferredIdFirst]. When `false`, a recording whose
     * stable id is [preferredStableId] comes first, then the recording whose id is [preferredId], then the rest in the
     * order they already had. When `true`, [preferredId] comes first, then [preferredStableId], then the rest. A
     * preference that is `null`, blank, or names no candidate changes nothing, and neither preference brings back a
     * recording [selection] left out.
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
        preferredStableId: String? = null,
        isPreferredIdFirst: Boolean = false,
    ): Flow<BibleAudioChapterRecordings> =
        channelFlow {
            val targetStableId = preferredStableId?.takeIf { it.isNotBlank() }
            val targetId = preferredId?.takeIf { it.isNotBlank() }
            val stableIdPriority = if (isPreferredIdFirst) 1 else 2
            val idPriority = if (isPreferredIdFirst) 2 else 1
            val catalog = BibleAudioSource.catalog(reference.versionId, audioBiblesApi)
            val listed = selection?.let { BibleAudioSource.selectedEntries(reference, catalog, it) } ?: catalog
            val candidates =
                listed
                    .filter { reference.verseStart == null || it.hasTimings }
                    .sortedByDescending { entry ->
                        when {
                            isPreferredIdFirst && targetId != null && entry.id == targetId -> idPriority
                            targetStableId != null && entry.stableId == targetStableId -> stableIdPriority
                            targetId != null && entry.id == targetId -> idPriority
                            else -> 0
                        }
                    }
            if (candidates.isEmpty()) {
                send(BibleAudioChapterRecordings(emptyList(), isSettled = true))
                return@channelFlow
            }
            val resolutions = Channel<CandidateResolution>(Channel.UNLIMITED)
            candidates.forEachIndexed { index, entry ->
                launch { resolutions.send(resolveCandidate(index, reference, entry)) }
            }
            val isResolved = BooleanArray(candidates.size)
            val eligible = arrayOfNulls<BibleAudioChapterRecording>(candidates.size)
            var hasFailure = false
            var sent: BibleAudioChapterRecordings? = null
            repeat(candidates.size) { count ->
                val resolution = resolutions.receive()
                isResolved[resolution.index] = true
                eligible[resolution.index] = resolution.recording
                if (resolution.hasFailure) hasFailure = true
                val resolvedPrefix = isResolved.indexOfFirst { !it }.takeIf { it >= 0 } ?: candidates.size
                val isPreferredKnown = eligible.take(resolvedPrefix).any { it != null }
                val found =
                    BibleAudioChapterRecordings(
                        eligible.filterNotNull(),
                        isSettled = count == candidates.lastIndex,
                        hasLookupFailure = hasFailure,
                    )
                if ((isPreferredKnown || found.isSettled) && found != sent) {
                    send(found)
                    sent = found
                }
            }
        }.flowOn(coverageDispatcher)

    private suspend fun resolveCandidate(
        index: Int,
        reference: BibleReference,
        entry: AudioBible,
    ): CandidateResolution =
        when (val result = BibleAudioSource.coverageResult(reference, entry, audioBiblesApi)) {
            is BibleAudioCoverageResult.Available -> {
                CandidateResolution(
                    index = index,
                    recording =
                        BibleAudioChapterRecording(
                            id = entry.id,
                            title = entry.title,
                            isDramatized = entry.isDramatized,
                            copyright = entry.copyright,
                            reference = reference,
                            clip = result.coverage.clip,
                            verses = result.coverage.verses,
                            stableId = entry.stableId,
                        ),
                    hasFailure = false,
                )
            }

            is BibleAudioCoverageResult.Unavailable -> {
                CandidateResolution(index = index, recording = null, hasFailure = false)
            }

            is BibleAudioCoverageResult.Failed -> {
                CandidateResolution(index = index, recording = null, hasFailure = true)
            }
        }

    private data class CandidateResolution(
        val index: Int,
        val recording: BibleAudioChapterRecording?,
        val hasFailure: Boolean,
    )
}
