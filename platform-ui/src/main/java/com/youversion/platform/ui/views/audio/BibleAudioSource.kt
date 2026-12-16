package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import kotlinx.coroutines.CancellationException
import java.net.URI
import java.net.URISyntaxException

/** The outcome of looking up a single recording's chapter coverage. */
internal sealed interface BibleAudioCoverageResult {
    /** The recording plays the requested passage. */
    data class Available(
        val coverage: BibleAudioCoverage,
    ) : BibleAudioCoverageResult

    /** The recording does not play the requested passage. */
    data object Unavailable : BibleAudioCoverageResult

    /** Fetching the chapter failed, so availability is unknown and may succeed on retry. */
    data class Failed(
        val cause: Exception,
    ) : BibleAudioCoverageResult
}

/** Finds a passage's audio through the Audio Bibles catalog and chapter routes. */
internal object BibleAudioSource {
    private const val PAGE_SIZE = 99
    private val preferredFormats = listOf("mp3", "hls")

    /**
     * Finds the first recording, in the server's order or the order [selection] returns, with audio and verse
     * timings for the whole of [reference].
     *
     * Without a [selection], each catalog page is tried before the next is fetched. With one, every page is fetched
     * first, because the selection sees the whole catalog.
     *
     * @return The clip, or `null` for a whole chapter or when no recording plays the passage.
     * @throws IllegalStateException if the catalog repeats a page token.
     * @throws com.youversion.platform.core.api.YouVersionNetworkException if a catalog page cannot be fetched.
     */
    suspend fun clip(
        reference: BibleReference,
        audioBiblesApi: AudioBiblesApi,
        selection: AudioBibleSelection? = null,
    ): BibleAudioClip? {
        if (reference.verseStart == null) return null
        if (selection != null) {
            val catalog = catalog(reference.versionId, audioBiblesApi)
            return playableClip(reference, selectedEntries(reference, catalog, selection), audioBiblesApi)
        }
        var clip: BibleAudioClip? = null
        forEachPage(reference.versionId, audioBiblesApi) { entries ->
            clip = playableClip(reference, entries, audioBiblesApi)
            clip == null
        }
        return clip
    }

    /**
     * Every recording of [versionId] the catalog lists, across all pages, in the server's order.
     *
     * @throws IllegalStateException if the catalog repeats a page token.
     * @throws com.youversion.platform.core.api.YouVersionNetworkException if a catalog page cannot be fetched.
     */
    suspend fun catalog(
        versionId: Int,
        audioBiblesApi: AudioBiblesApi,
    ): List<AudioBible> {
        val catalog = mutableListOf<AudioBible>()
        forEachPage(versionId, audioBiblesApi) { entries ->
            catalog += entries
            true
        }
        return catalog
    }

    /**
     * The recordings [selection] returns for [reference], in its order, keeping only those in [catalog] and each once.
     */
    fun selectedEntries(
        reference: BibleReference,
        catalog: List<AudioBible>,
        selection: AudioBibleSelection,
    ): List<AudioBible> {
        val catalogById = mutableMapOf<String, AudioBible>()
        for (entry in catalog) {
            catalogById.getOrPut(entry.id) { entry }
        }
        return selection(reference, catalog).mapNotNull { catalogById.remove(it.id) }
    }

    /**
     * The span of [entry]'s chapter audio that plays [reference], with its timed verses.
     *
     * @return The coverage, or `null` when the chapter cannot be fetched, is for another passage, has no length or
     *     no secure audio in a supported format, or its timings do not cover [reference] exactly.
     */
    suspend fun coverage(
        reference: BibleReference,
        entry: AudioBible,
        audioBiblesApi: AudioBiblesApi,
    ): BibleAudioCoverage? =
        (coverageResult(reference, entry, audioBiblesApi) as? BibleAudioCoverageResult.Available)?.coverage

    /**
     * Looks up the span of [entry]'s chapter audio that plays [reference], distinguishing a failed chapter request
     * from a recording that does not cover the passage.
     */
    suspend fun coverageResult(
        reference: BibleReference,
        entry: AudioBible,
        audioBiblesApi: AudioBiblesApi,
    ): BibleAudioCoverageResult {
        val chapter =
            try {
                audioBiblesApi.chapter(
                    audioBibleId = entry.id,
                    bookId = reference.bookUSFM.uppercase(),
                    chapterId = reference.chapter.toString(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return BibleAudioCoverageResult.Failed(e)
            }
        if (chapter == null || chapter.passageId != reference.chapterUSFM || chapter.durationMilliseconds <= 0) {
            return BibleAudioCoverageResult.Unavailable
        }
        val source =
            chapter.playbackSources
                .filter { it.url.isHttpsUrl() }
                .let { sources ->
                    preferredFormats.firstNotNullOfOrNull { format ->
                        sources.find { it.format == format }
                    }
                }
                ?: return BibleAudioCoverageResult.Unavailable
        val coverage =
            BibleAudioClip.cover(
                reference = reference,
                url = source.url,
                format = source.format,
                cues = chapter.cues(),
                durationMilliseconds = chapter.durationMilliseconds.toLong(),
            ) ?: return BibleAudioCoverageResult.Unavailable
        return BibleAudioCoverageResult.Available(coverage)
    }

    private suspend inline fun forEachPage(
        versionId: Int,
        audioBiblesApi: AudioBiblesApi,
        onPage: (List<AudioBible>) -> Boolean,
    ) {
        val usedPageTokens = mutableSetOf<String>()
        var pageToken: String? = null
        do {
            val page = audioBiblesApi.audioBibles(versionId = versionId, pageSize = PAGE_SIZE, pageToken = pageToken)
            if (!onPage(page.data.filter { versionId in it.versionIds })) return
            pageToken = page.nextPageToken
            check(pageToken == null || usedPageTokens.add(pageToken)) { "The catalog repeated a page token." }
        } while (pageToken != null)
    }

    private suspend fun playableClip(
        reference: BibleReference,
        entries: List<AudioBible>,
        audioBiblesApi: AudioBiblesApi,
    ): BibleAudioClip? =
        entries
            .filter { it.hasTimings }
            .firstNotNullOfOrNull { entry -> coverage(reference, entry, audioBiblesApi)?.clip }

    private fun AudioBibleChapter.cues(): List<BibleAudioCue> =
        timings.orEmpty().mapNotNull { timing ->
            val endMilliseconds = minOf(timing.endMilliseconds, durationMilliseconds)
            val isValid =
                timing.startMilliseconds >= 0 &&
                    endMilliseconds > timing.startMilliseconds &&
                    timing.endMilliseconds - endMilliseconds <= BibleAudioClip.DURATION_TOLERANCE_MILLISECONDS
            BibleAudioCue(
                passageId = timing.passageId,
                startMilliseconds = timing.startMilliseconds.toLong(),
                endMilliseconds = endMilliseconds.toLong(),
            ).takeIf { isValid }
        }

    private fun String.isHttpsUrl(): Boolean {
        val uri =
            try {
                URI(this)
            } catch (e: URISyntaxException) {
                return false
            }
        return uri.scheme.equals("https", ignoreCase = true) && uri.host != null
    }
}
