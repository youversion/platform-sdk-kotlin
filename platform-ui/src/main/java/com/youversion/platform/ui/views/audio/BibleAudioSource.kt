package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import kotlinx.coroutines.CancellationException
import java.net.URI
import java.net.URISyntaxException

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
        val versionId = reference.versionId
        val catalog = mutableListOf<AudioBible>()
        val usedPageTokens = mutableSetOf<String>()
        var pageToken: String? = null
        do {
            val page = audioBiblesApi.audioBibles(versionId = versionId, pageSize = PAGE_SIZE, pageToken = pageToken)
            val entries = page.data.filter { versionId in it.versionIds }
            if (selection == null) {
                playableClip(reference, entries, audioBiblesApi)?.let { return it }
            } else {
                catalog += entries
            }
            pageToken = page.nextPageToken
            check(pageToken == null || usedPageTokens.add(pageToken)) { "The catalog repeated a page token." }
        } while (pageToken != null)
        if (selection == null) return null
        return playableClip(reference, selectedEntries(reference, catalog, selection), audioBiblesApi)
    }

    private fun selectedEntries(
        reference: BibleReference,
        catalog: List<AudioBible>,
        selection: AudioBibleSelection,
    ): List<AudioBible> {
        val catalogById = mutableMapOf<String, AudioBible>()
        for (entry in catalog) {
            catalogById.putIfAbsent(entry.id, entry)
        }
        return selection(reference, catalog).mapNotNull { catalogById.remove(it.id) }
    }

    private suspend fun playableClip(
        reference: BibleReference,
        entries: List<AudioBible>,
        audioBiblesApi: AudioBiblesApi,
    ): BibleAudioClip? =
        entries
            .filter { it.hasTimings }
            .firstNotNullOfOrNull { entry -> clip(reference, entry, audioBiblesApi) }

    private suspend fun clip(
        reference: BibleReference,
        entry: AudioBible,
        audioBiblesApi: AudioBiblesApi,
    ): BibleAudioClip? {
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
                null
            }
        if (chapter == null || chapter.passageId != reference.chapterUSFM || chapter.durationMilliseconds <= 0) {
            return null
        }
        val source =
            chapter.playbackSources
                .filter { it.url.isHttpsUrl() }
                .let { sources ->
                    preferredFormats.firstNotNullOfOrNull { format ->
                        sources.find { it.format == format }
                    }
                }
                ?: return null
        return BibleAudioClip.clip(reference, source.url, source.format, chapter.cues())
    }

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
