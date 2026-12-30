package com.youversion.platform.core.bibles.domain

import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.api.fetchAllPages
import com.youversion.platform.core.bibles.api.BiblesEndpoints
import com.youversion.platform.core.bibles.data.BibleVersionCache
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.utilities.InFlightTasks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Collator
import java.util.Locale

internal enum class BibleVersionDownloadStatus {
    DOWNLOADABLE,
    DOWNLOADED,
    NOT_DOWNLOADABLE,
}

/**
 * Provides Bible versions and listings of permitted versions, reading a version from memory, then the temporary
 * cache, then the downloaded store before fetching it from the network, and manages downloaded versions.
 */
public class BibleVersionRepository(
    private val memoryCache: BibleVersionCache,
    private val temporaryCache: BibleVersionCache,
    private val persistentCache: BibleVersionCache,
) {
    private val inFlightTasks = InFlightTasks<Int, BibleVersion>()

    /** In-memory cache of bible versions which have been fetched by language */
    private var versionsInLanguage: MutableMap<String, List<BibleVersion>> = mutableMapOf()
    private val fullVersionsMutex = Mutex()

    /** The ids of the Bible versions downloaded for offline reading. */
    public val downloadedVersions: List<Int>
        get() = persistentCache.storedVersionIds

    /** Holds minimal information about all Bible versions available to this app, in all languages. */
    public var permittedVersions: List<BibleVersion>? = null
        private set

    private val permittedVersionsMutex = Mutex()

    // ----- Versions

    /**
     * Returns Bible version [id] from memory, the temporary cache or the downloaded store, without a network request.
     * A version found outside memory is copied into memory.
     *
     * @return The version, or `null` when no cache holds an unexpired copy.
     */
    public suspend fun versionIfCached(id: Int): BibleVersion? {
        memoryCache.version(id)?.let { return it.value }

        temporaryCache.version(id)?.let {
            memoryCache.addVersion(it.value, it.expiresAt)
            return it.value
        }

        persistentCache.version(id)?.let {
            memoryCache.addVersion(it.value)
            return it.value
        }

        return null
    }

    /**
     * Returns Bible version [id] with its metadata and books, from a cache when one holds it and otherwise from the
     * network. A failure to read the caches is ignored and the version is fetched instead. A network result is kept in
     * memory, and also in the temporary cache unless the response forbids caching. Callers asking for the same
     * version at the same time share one request.
     *
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] when the version is not cached and a
     *     server answers with an error or its response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun version(id: Int): BibleVersion {
        // Try to get from cache first
        try {
            versionIfCached(id)?.let { return it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("BibleVersionRepository.version: $e")
        }

        return inFlightTasks.result(id) {
            val response = BiblesEndpoints.versionResponse(id)
            val version = response.value
            memoryCache.addVersion(version, response.expiresAt)
            if (response.isCacheable) {
                temporaryCache.addVersion(version, response.expiresAt)
            }
            version
        }
    }

    /** Returns whether Bible version [id] is downloaded. */
    public fun versionIsPresent(id: Int): Boolean = persistentCache.versionIsPresent(id)

    /**
     * Downloads Bible version [id]'s metadata and books to the persistent store for offline reading, and removes its
     * copy from the temporary cache. Does nothing when the version is already downloaded. Chapter content is not
     * downloaded.
     *
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] when the version is not cached and a
     *     server answers with an error or its response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun downloadVersion(id: Int) {
        if (persistentCache.versionIsPresent(id)) {
            return
        }
        val version = version(id)
        persistentCache.addVersion(version)
        temporaryCache.removeVersion(id) // Don't want 2 copies
    }

    internal fun downloadStatus(id: Int): BibleVersionDownloadStatus {
        if (persistentCache.versionIsPresent(id)) {
            return BibleVersionDownloadStatus.DOWNLOADED
        }

        // TODO: look at the BibleVersion to see if it's downloadable or not.
        return BibleVersionDownloadStatus.NOT_DOWNLOADABLE
    }

    /** Removes Bible version [id]'s metadata from memory, the temporary cache and the downloaded store. */
    public suspend fun removeVersion(id: Int) {
        memoryCache.removeVersion(id)
        temporaryCache.removeVersion(id)
        persistentCache.removeVersion(id)
    }

    /**
     * Removes expired entries from every cache tier, then removes the metadata of every version from every tier
     * except those in [permittedIds] that [YouVersionPlatformConfiguration.excludedVersionIds] does not exclude. An
     * empty [permittedIds] removes them all.
     */
    public suspend fun removeUnpermittedVersions(permittedIds: Set<Int>) {
        removeExpiredContent()
        val allowedIds = permittedIds - YouVersionPlatformConfiguration.excludedVersionIds
        memoryCache.removeUnpermittedVersions(allowedIds)
        temporaryCache.removeUnpermittedVersions(allowedIds)
        persistentCache.removeUnpermittedVersions(allowedIds)
    }

    /** Removes expired entries from every cache tier. */
    public suspend fun removeExpiredContent() {
        memoryCache.removeExpiredEntries()
        temporaryCache.removeExpiredEntries()
        persistentCache.removeExpiredEntries()
    }

    /**
     * Fetches permitted versions in one request that asks for all of them in a single page, with only their ids and
     * language tags, filtered by the configured version and language filters. Each call makes a new request;
     * [permittedVersionsListing] keeps its result.
     *
     * @param languageTag The language to list versions for, or `null` for all languages.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] if the server answers with an error or
     *     the response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun permittedVersions(languageTag: String? = null): List<BibleVersion> =
        YouVersionApi.bible
            .versions(
                languageCode = languageTag,
                fields =
                    listOf(
                        BibleVersion.CodingKey.ID,
                        BibleVersion.CodingKey.LANGUAGE_TAG,
                    ),
            ).data
            .filter { it.isPermittedByConfiguration() }

    /**
     * Returns minimal information about all Bible versions available to this app, in all languages
     */
    public suspend fun permittedVersionsListing(): List<BibleVersion> =
        permittedVersionsMutex.withLock {
            permittedVersions ?: permittedVersions().also { permittedVersions = it }
        }

    /**
     * Clears the in-memory listings of versions returned by [permittedVersionsListing] and [fullVersions].
     * Call this when the configured [YouVersionPlatformConfiguration.permittedLanguageTags],
     * [YouVersionPlatformConfiguration.permittedVersionIds] or
     * [YouVersionPlatformConfiguration.excludedVersionIds] change so callers do not receive stale
     * filtered results from a previous configuration.
     *
     * Reassigns rather than mutates the language-keyed map so a fetch already running under
     * [fullVersionsMutex] keeps its own reference and only its post-fetch write becomes orphaned —
     * the next call reads the fresh map and triggers a refetch.
     */
    public fun clearVersionListings() {
        permittedVersions = null
        versionsInLanguage = mutableMapOf()
    }

    /**
     * Returns every permitted version in [languageTag], fetching all pages of the listing, without repeats, sorted
     * by title in that language's collation order. The result is kept in memory per [languageTag] until
     * [clearVersionListings] is called.
     *
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] if the server answers with an error or
     *     a response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun fullVersions(languageTag: String): List<BibleVersion> =
        fullVersionsMutex.withLock {
            versionsInLanguage[languageTag]?.let { return@withLock it }

            val unsortedVersions =
                fetchAllPages { pageToken ->
                    YouVersionApi.bible.versions(
                        languageCode = languageTag,
                        pageSize = 99,
                        pageToken = pageToken,
                    )
                }.filter { it.isPermittedByConfiguration() }

            fun comparableString(bibleVersion: BibleVersion): String =
                bibleVersion.localizedTitle ?: bibleVersion.title ?: bibleVersion.localizedAbbreviation
                    ?: bibleVersion.abbreviation
                    ?: bibleVersion.id.toString()

            // collator allows for locale-specific string comparisons
            val collator = Collator.getInstance(Locale.forLanguageTag(languageTag))
            val result =
                unsortedVersions
                    .distinctBy { it.id }
                    .sortedWith { a, b ->
                        val aTitle = comparableString(a).lowercase()
                        val bTitle = comparableString(b).lowercase()
                        collator.compare(aTitle, bTitle)
                    }
            versionsInLanguage[languageTag] = result
            result
        }
}

/**
 * Returns true when this version satisfies the configured
 * [YouVersionPlatformConfiguration.excludedVersionIds],
 * [YouVersionPlatformConfiguration.permittedLanguageTags] and
 * [YouVersionPlatformConfiguration.permittedVersionIds] filters. A `null` allowlist means
 * "no restriction" on that dimension; an exclusion always wins over
 * [YouVersionPlatformConfiguration.permittedVersionIds].
 */
@PlatformInternalApi
public fun BibleVersion.isPermittedByConfiguration(): Boolean {
    if (!YouVersionPlatformConfiguration.isPermittedByVersionIdFilters(id)) return false
    YouVersionPlatformConfiguration.permittedLanguageTags?.let { permittedTags ->
        if (languageTag == null || languageTag !in permittedTags) return false
    }
    return true
}
