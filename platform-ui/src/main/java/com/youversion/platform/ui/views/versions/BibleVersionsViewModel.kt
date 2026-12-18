package com.youversion.platform.ui.views.versions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.domain.isPermittedByConfiguration
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.core.organizations.models.Organization
import com.youversion.platform.ui.views.components.LanguageRowItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * @param onVersionChange called when the user has chosen a new version (or their first). A later change the host
 *   makes to the initial version updates [State.currentVersion] and does not call this when that version loads. It
 *   does call this when that version cannot load and a fallback is shown, and when the reader picks the version
 *   already shown while a different version is still loading. The caller should ensure their current reference
 *   exists in this new version and choose a new one if not.
 */
@PlatformInternalApi
public class BibleVersionsViewModel(
    initialVersionId: Int? = null,
    private val onVersionChange: (BibleVersion) -> Unit,
    private val languageRepository: LanguageRepository,
    private val bibleVersionRepository: BibleVersionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(State())
    public val state: StateFlow<State> by lazy { _state.asStateFlow() }

    private val versionChoices = Channel<Event>(Channel.CONFLATED)
    internal val events: Flow<Event> = versionChoices.receiveAsFlow()

    private var requestedVersionId: Int? = initialVersionId
    private var versionJob: Job? = null

    init {
        loadRequestedVersion(initialVersionId, reportsChoice = true)
        loadVersions()
    }

    private fun loadRequestedVersion(
        versionId: Int?,
        reportsChoice: Boolean,
    ) {
        versionJob?.cancel()
        versionJob =
            viewModelScope.launch {
                loadVersion(versionId = versionId, reportsChoice = reportsChoice)
            }
    }

    private suspend fun loadVersion(
        versionId: Int?,
        reportsChoice: Boolean,
    ) {
        var loadedVersion: BibleVersion? = null
        if (versionId != null && YouVersionPlatformConfiguration.isPermittedByVersionIdFilters(versionId)) {
            try {
                loadedVersion = bibleVersionRepository.version(id = versionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("Error loading default version", e)
            }
        }
        if (loadedVersion != null && loadedVersion.isPermittedByConfiguration()) {
            setCurrentVersion(loadedVersion, reportsChoice, loadedForVersionId = versionId)
        } else {
            selectFallbackVersion(reportsChoice, requestedVersionId = versionId)
        }
    }

    private fun syncInitialVersion(versionId: Int) {
        if (versionId == requestedVersionId) return
        requestedVersionId = versionId
        while (versionChoices.tryReceive().getOrNull() != null) {
            continue
        }
        loadRequestedVersion(versionId, reportsChoice = false)
    }

    private fun setCurrentVersion(
        version: BibleVersion,
        reportsChoice: Boolean,
        loadedForVersionId: Int? = version.id,
    ) {
        val isDifferentFromShown = _state.value.currentVersion?.id != version.id
        val isDifferentFromRequest = this.requestedVersionId != version.id
        val isNewChoice = isDifferentFromShown || isDifferentFromRequest
        val isFallbackForRequest = loadedForVersionId != null && version.id != loadedForVersionId
        versionJob?.cancel()
        versionJob = null
        this.requestedVersionId = version.id
        _state.update { it.copy(currentVersion = version) }
        if ((!reportsChoice || !isNewChoice) && !isFallbackForRequest) return
        onVersionChange(version)
        versionChoices.trySend(VersionChosen(version))
    }

    private suspend fun selectFallbackVersion(
        reportsChoice: Boolean,
        requestedVersionId: Int? = null,
    ) {
        val fallbackId = acceptableFallbackVersionId()
        val version =
            fallbackId?.let {
                try {
                    bibleVersionRepository.version(id = it)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        if (version == null) {
            // TODO: navigate to the VersionsScreen so user can select a version.
            return
        }
        setCurrentVersion(version, reportsChoice, loadedForVersionId = requestedVersionId)
    }

    private suspend fun acceptableFallbackVersionId(): Int? {
        val downloads =
            bibleVersionRepository.downloadedVersions
                .filter { YouVersionPlatformConfiguration.isPermittedByVersionIdFilters(it) }
        val hasAllowlistFilters =
            YouVersionPlatformConfiguration.permittedLanguageTags != null ||
                YouVersionPlatformConfiguration.permittedVersionIds != null

        // Without filters configured, every downloaded version is permitted, so keep the offline-friendly
        // fast path and avoid a network round trip.
        if (!hasAllowlistFilters) {
            downloads.firstOrNull()?.let { return it }
        }

        val versions =
            try {
                bibleVersionRepository.permittedVersionsListing()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("Could not fetch the permitted versions.", e)
                return null
            }

        // With filters configured, intersect downloads with the already-filtered listing so a downloaded
        // version excluded by either filter is not returned as the fallback.
        if (hasAllowlistFilters) {
            val permittedIdSet = versions.mapTo(mutableSetOf()) { it.id }
            downloads.firstOrNull { it in permittedIdSet }?.let { return it }
        }

        versions.firstOrNull { it.languageTag == "en" }?.let { return it.id }
        return versions.firstOrNull()?.id
    }

    /**
     * Loads permitted and active-language listings concurrently. Each [async] block catches its own
     * exceptions so the [kotlinx.coroutines.Deferred] always completes successfully with a [Result],
     * guaranteeing both requests run to completion regardless of individual failures. When both fail,
     * the active-language error is attached via [Throwable.addSuppressed] so logging retains both
     * causes. State is only updated when both succeed; on any failure [State.hasLoadFailed] is set so
     * the empty-state UI can distinguish a failed load from a genuinely empty result.
     */
    private fun loadVersions() {
        viewModelScope.launch {
            try {
                val deferredPermittedVersions =
                    async {
                        try {
                            Result.success(bibleVersionRepository.permittedVersionsListing())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                val deferredActiveLanguageVersions =
                    async {
                        try {
                            val chosenLanguage = _state.value.activeLanguageTag
                            Result.success(bibleVersionRepository.fullVersions(chosenLanguage))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }

                val permittedResult = deferredPermittedVersions.await()
                val activeResult = deferredActiveLanguageVersions.await()

                if (permittedResult.isFailure || activeResult.isFailure) {
                    combineConcurrentLoadFailures(permittedResult, activeResult)
                }

                _state.update {
                    it.copy(
                        activeLanguageVersions = activeResult.getOrThrow(),
                        permittedMinimalVersions = permittedResult.getOrThrow(),
                        hasLoadFailed = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("Error loading versions", e)
                _state.update { it.copy(hasLoadFailed = true) }
            } finally {
                _state.update { it.copy(initializing = false) }
            }
        }
    }

    private fun loadVersionsForLanguage(languageTag: String) {
        viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        initializing = true,
                        activeLanguageTag = languageTag,
                        versionSearchQuery = "",
                        languageSearchQuery = "",
                    )
                }
                val versions = bibleVersionRepository.fullVersions(languageTag)
                val languageName = languageRepository.languageName(languageTag)
                _state.update {
                    it.copy(
                        activeLanguageVersions = versions,
                        activeLanguageName = languageName,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("Error loading versions for language $languageTag", e)
            } finally {
                _state.update { it.copy(initializing = false) }
            }
        }
    }

    public fun onAction(action: Action) {
        when (action) {
            is Action.VersionInfoTapped -> {
                loadOrganization(bibleVersion = action.bibleVersion)
                _state.update { it.copy(selectedBibleVersion = action.bibleVersion) }
            }

            is Action.VersionDismissed -> {
                _state.update { it.copy(selectedBibleVersion = null, selectedOrganization = null) }
            }

            is Action.VersionSelected -> {
                setCurrentVersion(action.bibleVersion, reportsChoice = true)
                _state.update { it.copy(versionSearchQuery = "") }
            }

            is SyncInitialVersion -> {
                syncInitialVersion(action.versionId)
            }

            is Action.LanguageSelected -> {
                loadVersionsForLanguage(action.languageTag)
            }

            is Action.LanguagesOpened -> {
                loadLanguages()
            }

            is Action.VersionSearchQueryChanged -> {
                _state.update { it.copy(versionSearchQuery = action.query) }
            }

            is Action.LanguageSearchQueryChanged -> {
                _state.update { it.copy(languageSearchQuery = action.query) }
            }
        }
    }

    private fun loadOrganization(bibleVersion: BibleVersion) {
        viewModelScope.launch {
            bibleVersion.organizationId?.let {
                try {
                    val org = YouVersionApi.organizations.organization(it)
                    _state.update { it.copy(selectedOrganization = org) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.e("Failed to get org", e)
                }
            }
        }
    }

    private fun loadLanguages() {
        if (_state.value.allLanguages.isNotEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(languagesInitializing = true) }
            try {
                languageRepository.loadLanguageNames(null)

                val allPermittedLanguageTags = languageRepository.allPermittedLanguageTags()
                val allLanguages =
                    allPermittedLanguageTags
                        .map { tag ->
                            LanguageRowItem(
                                languageTag = tag,
                                displayName = languageRepository.languageName(tag),
                                localeDisplayName = null,
                            )
                        }

                val suggestedLanguageTags = languageRepository.suggestedLanguageTags()
                val suggestedLanguages =
                    suggestedLanguageTags
                        .map { tag ->
                            LanguageRowItem(
                                languageTag = tag,
                                displayName = languageRepository.languageName(tag),
                                localeDisplayName = null,
                            )
                        }

                _state.update {
                    it.copy(
                        suggestedLanguages = suggestedLanguages,
                        allLanguages = allLanguages,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("Failed to get languages", e)
            } finally {
                _state.update { it.copy(languagesInitializing = false) }
            }
        }
    }

    // ----- State
    @PlatformInternalApi
    public data class State(
        val initializing: Boolean = true,
        val currentVersion: BibleVersion? = null,
        val permittedMinimalVersions: List<BibleVersion> = emptyList(),
        val activeLanguageVersions: List<BibleVersion> = emptyList(),
        val activeLanguageTag: String = "en",
        val activeLanguageName: String = "English",
        val showBibleVersionLoading: Boolean = false,
        val selectedBibleVersion: BibleVersion? = null,
        val selectedOrganization: Organization? = null,
        val versionSearchQuery: String = "",
        val languageSearchQuery: String = "",
        val suggestedLanguages: List<LanguageRowItem> = emptyList(),
        val allLanguages: List<LanguageRowItem> = emptyList(),
        val languagesInitializing: Boolean = false,
        val hasLoadFailed: Boolean = false,
    ) {
        val versionsCount: Int
            get() = permittedMinimalVersions.count()
        val languagesCount: Int
            get() =
                permittedMinimalVersions
                    .distinctBy { it.languageTag }
                    .count()

        val showEmptyState: Boolean
            get() = !initializing && !hasLoadFailed && permittedMinimalVersions.isEmpty()

        val activeLanguageVersionsCount: Int
            get() =
                permittedMinimalVersions
                    .count { it.languageTag == activeLanguageTag }

        /**
         * Whether the language selector should be shown. While the permitted-versions list is still
         * loading we show the selector; once loaded we hide it when only a single language is
         * available so users are not presented with a no-op picker.
         */
        val showLanguageSelector: Boolean
            get() = initializing || languagesCount > 1

        val filteredVersions: List<BibleVersion>
            get() =
                if (versionSearchQuery.isBlank()) {
                    activeLanguageVersions
                } else {
                    activeLanguageVersions.filter { version ->
                        version.title?.contains(versionSearchQuery, ignoreCase = true) == true ||
                            version.abbreviation?.contains(versionSearchQuery, ignoreCase = true) == true ||
                            version.localizedAbbreviation?.contains(versionSearchQuery, ignoreCase = true) == true ||
                            version.localizedTitle?.contains(versionSearchQuery, ignoreCase = true) == true
                    }
                }
        val filteredAllLanguages: List<LanguageRowItem>
            get() = filterLanguages(allLanguages, languageSearchQuery)

        /** The number of languages the All tab lists. */
        val allLanguagesCount: Int
            get() = allLanguages.size
    }

    // ----- Events
    @PlatformInternalApi
    public sealed interface Event

    // ----- Actions
    @PlatformInternalApi
    public sealed interface Action {
        @PlatformInternalApi
        public data class VersionInfoTapped(
            val bibleVersion: BibleVersion,
        ) : Action

        @PlatformInternalApi
        public data object VersionDismissed : Action

        @PlatformInternalApi
        public data class VersionSelected(
            val bibleVersion: BibleVersion,
        ) : Action

        /** Lists the versions in the language with [languageTag], clearing both search queries. */
        @PlatformInternalApi
        public data class LanguageSelected(
            val languageTag: String,
        ) : Action

        /** Loads the suggested and permitted languages, unless they are already loaded. */
        @PlatformInternalApi
        public data object LanguagesOpened : Action

        /** Filters the listed versions by [query]. */
        @PlatformInternalApi
        public data class VersionSearchQueryChanged(
            val query: String,
        ) : Action

        /** Filters the listed languages by [query]. */
        @PlatformInternalApi
        public data class LanguageSearchQueryChanged(
            val query: String,
        ) : Action
    }
}

/**
 * The reader picked [version]. The host's own initial-version change does not emit this.
 */
internal data class VersionChosen(
    val version: BibleVersion,
) : BibleVersionsViewModel.Event

/**
 * Shows [versionId] when the host changes the passage's version after the picker was created.
 *
 * Only [BibleVersionPickingButton] sends this. It stays internal so it is not part of the public action set.
 */
internal class SyncInitialVersion(
    val versionId: Int,
) : BibleVersionsViewModel.Action {
    override fun equals(other: Any?): Boolean = other is SyncInitialVersion && other.versionId == versionId

    override fun hashCode(): Int = versionId.hashCode()

    override fun toString(): String = "SyncInitialVersion(versionId=$versionId)"
}

/**
 * Throws the permitted-list failure when present, otherwise the active-language failure. When both
 * [Result]s fail, the active-language exception is [Throwable.addSuppressed] on the primary so callers
 * (for example [Logger]) see both concurrent errors.
 */
internal fun combineConcurrentLoadFailures(
    permittedResult: Result<List<BibleVersion>>,
    activeResult: Result<List<BibleVersion>>,
): Nothing {
    val primary = permittedResult.exceptionOrNull() ?: activeResult.exceptionOrNull()!!
    if (permittedResult.isFailure && activeResult.isFailure) {
        activeResult.exceptionOrNull()?.let { secondary ->
            if (secondary !== primary) {
                primary.addSuppressed(secondary)
            }
        }
    }
    throw primary
}

private fun filterLanguages(
    languages: List<LanguageRowItem>,
    query: String,
): List<LanguageRowItem> {
    if (query.isNotBlank()) {
        return languages.filter { it.displayName.contains(query, ignoreCase = true) }
    }
    return languages
}
