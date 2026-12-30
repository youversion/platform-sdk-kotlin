package com.youversion.platform.core.bibles.domain

import co.touchlab.kermit.Logger
import com.youversion.platform.core.bibles.api.BiblesEndpoints
import com.youversion.platform.core.bibles.data.BibleVersionCache
import com.youversion.platform.core.utilities.InFlightTasks

/**
 * Provides chapter content for Bible versions, reading it from memory, then the temporary cache, then the
 * downloaded store, and fetching it from the network only when none of them holds it.
 */
public class BibleChapterRepository(
    private val memoryCache: BibleVersionCache,
    private val temporaryCache: BibleVersionCache,
    private val persistentCache: BibleVersionCache,
) {
    private val inFlightTasks = InFlightTasks<String, String>()

    /**
     * Returns the HTML content of [reference]'s chapter. Every cache keys content by chapter, so pass a reference
     * without verses: a verse reference returns the cached chapter when there is one, and otherwise fetches only those
     * verses and caches them as the chapter. A network result is kept in memory, and also in the temporary cache
     * unless the response forbids caching. Callers asking for the same chapter at the same time share one request.
     *
     * @param reference The chapter to return, which also names the Bible version.
     * @return The passage content as HTML.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] when the content is not cached and the
     *     server answers with an error or its response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun chapter(reference: BibleReference): String {
        memoryCache.chapterContent(reference)?.let {
            return it.value
        }

        temporaryCache.chapterContent(reference)?.let {
            memoryCache.addChapterContents(it.value, reference, it.expiresAt)
            return it.value
        }

        persistentCache.chapterContent(reference)?.let {
            memoryCache.addChapterContents(it.value, reference)
            return it.value
        }

        val cacheKey = cacheKey(reference)
        Logger.d { "$cacheKey Not found in any cache. Fetching from network..." }

        return inFlightTasks.result(cacheKey) {
            val response = BiblesEndpoints.passageResponse(reference)
            val contents = response.value.content
            memoryCache.addChapterContents(contents, reference, response.expiresAt)
            if (response.isCacheable) {
                temporaryCache.addChapterContents(contents, reference, response.expiresAt)
            }
            contents
        }
    }

    private fun cacheKey(reference: BibleReference): String = "${reference.versionId}_${reference.chapterUSFM}"

    /** Removes every chapter of Bible version [versionId] from memory, the temporary cache and the downloaded store. */
    public suspend fun removeVersionChapters(versionId: Int) {
        memoryCache.removeVersionChapters(versionId)
        temporaryCache.removeVersionChapters(versionId)
        persistentCache.removeVersionChapters(versionId)
    }
}
