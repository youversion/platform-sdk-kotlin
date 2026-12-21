package com.youversion.platform.core

import android.content.Context
import androidx.annotation.RestrictTo
import co.touchlab.kermit.Logger
import com.youversion.platform.core.YouVersionPlatformConfiguration.configure
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.users.model.SignInWithYouVersionPermission
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.core.utilities.exceptions.YouVersionNotConfiguredException
import com.youversion.platform.core.utilities.koin.PlatformCoreKoinComponent
import com.youversion.platform.core.utilities.koin.startCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Date

public object YouVersionPlatformConfiguration {
    private const val DEFAULT_API_HOST = "api.youversion.com"
    private const val DEFAULT_AUTH_CALLBACK = "youversionauth://callback"
    private val _configState = MutableStateFlow<Config?>(null)
    public val configState: StateFlow<Config?> = _configState.asStateFlow()

    private val config: Config?
        get() = _configState.value
    public val appKey: String?
        get() = config?.appKey

    /**
     * The name of the host app, shown in the sign-in prompt so the reader knows who is asking. When `null` or
     * blank, the prompt names the host app by its launcher label.
     */
    public val appName: String?
        get() = config?.appName

    /**
     * The host app's own reason for asking the reader to sign in, shown above the standard explanation in the
     * sign-in prompt. Omitted from the prompt when `null` or blank. Supports `**bold**` markdown.
     */
    public val signInPromptMessage: String?
        get() = config?.signInPromptMessage

    public val authCallback: String
        get() = config?.authCallback ?: DEFAULT_AUTH_CALLBACK
    public val apiHost: String
        get() = config?.apiHost ?: DEFAULT_API_HOST
    public val hostEnv: String?
        get() = config?.hostEnv
    public val installId: String?
        get() = config?.installId
    public val accessToken: String?
        get() = config?.accessToken
    public val refreshToken: String?
        get() = config?.refreshToken
    public val idToken: String?
        get() = config?.idToken
    public val expiryDate: Date?
        get() = config?.expiryDate

    /**
     * When set, only Bible versions whose `languageTag` is in this set are made available
     * in the version picker UI and other version listings. When `null` (the default), versions
     * in all languages are available. Tags follow BCP 47 (e.g. `"en"` for English).
     */
    public val permittedLanguageTags: Set<String>?
        get() = config?.permittedLanguageTags

    /**
     * When set, Bible versions whose `id` is not in this set are withheld from the version picker UI
     * and other version listings. When `null` (the default), no version is withheld on this basis.
     * Combines with [permittedLanguageTags] — a version must satisfy both filters to be available —
     * and is overruled by [excludedVersionIds], so an id named by both is not available.
     */
    public val permittedVersionIds: Set<Int>?
        get() = config?.permittedVersionIds

    /**
     * Bible version IDs to withhold from the version picker UI, other version listings, and automatic
     * fallbacks. Empty by default, which withholds nothing. Takes precedence over
     * [permittedVersionIds].
     */
    public val excludedVersionIds: Set<Int>
        get() = config?.excludedVersionIds.orEmpty()

    /**
     * Whether the SDK may offer to sign the user in to YouVersion.
     *
     * When `false`, the reader hides the highlight colors from a signed-out reader rather than offering a control
     * that could never work, and a highlight action cannot start a sign-in flow. A reader who is already signed in
     * keeps their highlight colors, since they need nothing further. Defaults to `true`.
     */
    public val isSignInEnabled: Boolean
        get() = config?.isSignInEnabled ?: true

    /**
     * The raw values of the permissions the signed-in user has granted to this app, such as
     * [YouVersionPermissions.HIGHLIGHTS]. Empty when signed out, or when the user has granted nothing.
     */
    public val grantedPermissionValues: Set<String>
        get() = config?.grantedPermissionValues.orEmpty()

    /** The granted permissions this SDK version names, without the values it does not. */
    @Deprecated("Use grantedPermissionValues instead.", ReplaceWith("grantedPermissionValues"))
    public val grantedPermissions: Set<SignInWithYouVersionPermission>
        get() = config?.grantedPermissions.orEmpty()

    public val isSignedIn: Boolean
        get() = accessToken != null

    /**
     * Whether a Bible version with this [versionId] satisfies [excludedVersionIds] and
     * [permittedVersionIds]. Synchronous, so it is usable offline and before anything is fetched.
     *
     * This is only the id half of a permitted version: [permittedLanguageTags] needs the version's
     * `languageTag`, which is only available from a suspending lookup. Callers that can suspend should
     * filter against
     * [com.youversion.platform.core.bibles.domain.BibleVersionRepository.permittedVersionsListing] instead.
     */
    @PlatformInternalApi
    public fun isPermittedByVersionIdFilters(versionId: Int): Boolean {
        if (versionId in excludedVersionIds) return false
        permittedVersionIds?.let { permittedIds ->
            if (versionId !in permittedIds) return false
        }
        return true
    }

    public fun configure(
        context: Context,
        appKey: String?,
        authCallback: String = DEFAULT_AUTH_CALLBACK,
        accessToken: String? = null,
        refreshToken: String? = null,
        idToken: String? = null,
        expiryDate: Date? = null,
        apiHost: String = DEFAULT_API_HOST,
        hostEnv: String? = null,
        permittedLanguageTags: Set<String>? = null,
        permittedVersionIds: Set<Int>? = null,
        excludedVersionIds: Set<Int> = emptySet(),
        isSignInEnabled: Boolean = true,
        appName: String? = null,
        signInPromptMessage: String? = null,
    ) {
        if (config != null) {
            Logger.w("YouVersionPlatform SDK has already been configured. Reconfiguring.")
            _configState.value = null // Emit a null state to notify observers of reconfiguration
            PlatformKoinGraph.stop()
        }

        // This establishes the Dependency Graph which can only be called once.
        PlatformKoinGraph.startCore(context)

        // Now configure the SDK, use DI to provide any dependencies needed during configuration.
        configure(
            appKey = appKey,
            authCallback = authCallback,
            accessToken = accessToken,
            refreshToken = refreshToken,
            idToken = idToken,
            expiryDate = expiryDate,
            apiHost = apiHost,
            hostEnv = hostEnv,
            permittedLanguageTags = permittedLanguageTags,
            permittedVersionIds = permittedVersionIds,
            excludedVersionIds = excludedVersionIds,
            isSignInEnabled = isSignInEnabled,
            appName = appName,
            signInPromptMessage = signInPromptMessage,
        )

        // Sweep expired Bible content in the background on each launch.
        val bibleVersionRepository = PlatformCoreKoinComponent.bibleVersionRepository
        CoroutineScope(SupervisorJob() + PlatformCoreKoinComponent.backgroundDispatcher).launch {
            bibleVersionRepository.removeExpiredContent()
        }
    }

    internal fun configure(
        appKey: String?,
        authCallback: String = DEFAULT_AUTH_CALLBACK,
        accessToken: String? = null,
        refreshToken: String? = null,
        idToken: String? = null,
        expiryDate: Date? = null,
        apiHost: String = DEFAULT_API_HOST,
        hostEnv: String? = null,
        permittedLanguageTags: Set<String>? = null,
        permittedVersionIds: Set<Int>? = null,
        excludedVersionIds: Set<Int> = emptySet(),
        isSignInEnabled: Boolean = true,
        appName: String? = null,
        signInPromptMessage: String? = null,
    ) {
        val sessionRepository = PlatformCoreKoinComponent.sessionRepository
        val previousConfig = config

        // The tokens a caller passes describe one session, so the ones they left out are filled in from storage only
        // when storage holds that same session. Each is compared against its own stored counterpart rather than
        // through a single session id, which names a whole set and so cannot match a partial one. An access token
        // passed alone names no session, and stays the caller's to prove with the refresh or ID token beside it.
        val passedAccountId = YouVersionApi.accountId(idToken)
        val shouldKeepStoredSession =
            (accessToken == null && refreshToken == null && idToken == null) ||
                (accessToken != null && accessToken == sessionRepository.accessToken) ||
                (refreshToken != null && refreshToken == sessionRepository.refreshToken) ||
                (passedAccountId != null && passedAccountId == YouVersionApi.accountId(sessionRepository.idToken))

        // Cleared rather than left in storage for a later saveAuthData to restore, since that compares the tokens it
        // is given against the configuration rather than against storage.
        if (!shouldKeepStoredSession) {
            sessionRepository.grantedPermissionValues = emptySet()
        }

        _configState.value =
            Config(
                appKey = appKey,
                authCallback = authCallback,
                apiHost = apiHost,
                hostEnv = hostEnv,
                installId = sessionRepository.installId,
                accessToken = accessToken ?: sessionRepository.accessToken.takeIf { shouldKeepStoredSession },
                refreshToken = refreshToken ?: sessionRepository.refreshToken.takeIf { shouldKeepStoredSession },
                idToken = idToken ?: sessionRepository.idToken.takeIf { shouldKeepStoredSession },
                expiryDate = expiryDate ?: sessionRepository.expiryDate.takeIf { shouldKeepStoredSession },
                refreshedSessionId = sessionRepository.refreshedSessionId.takeIf { shouldKeepStoredSession },
                permittedLanguageTags = permittedLanguageTags,
                permittedVersionIds = permittedVersionIds,
                excludedVersionIds = excludedVersionIds,
                grantedPermissionValues = sessionRepository.grantedPermissionValues,
                isSignInEnabled = isSignInEnabled,
                appName = appName,
                signInPromptMessage = signInPromptMessage,
            )

        // The Koin graph (and therefore the BibleVersionRepository singleton) survives reconfiguration
        // through the internal overload, so the in-memory version listings — which were filtered using
        // the previous configuration — must be invalidated when the filters change.
        val hasFilterChange =
            previousConfig != null &&
                (
                    previousConfig.permittedLanguageTags != permittedLanguageTags ||
                        previousConfig.permittedVersionIds != permittedVersionIds ||
                        previousConfig.excludedVersionIds != excludedVersionIds
                )
        if (hasFilterChange) {
            PlatformCoreKoinComponent.bibleVersionRepository.clearVersionListings()
        }
    }

    /**
     * Sets the copy the sign-in prompt shows, leaving the rest of the configuration alone.
     *
     * Meant only for the deprecated reader parameters that used to carry these values, so that a host app passing
     * them still gets the prompt it expects. New code should pass [appName] and [signInPromptMessage] to [configure].
     *
     * @param appName The name of the host app, shown in the sign-in prompt.
     * @param signInPromptMessage The host app's own reason for asking, replacing any already configured.
     * @throws YouVersionNotConfiguredException If [configure] has not been called first.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public fun configureSignIn(
        appName: String,
        signInPromptMessage: String?,
    ) {
        val currentConfig = config ?: throw YouVersionNotConfiguredException()
        _configState.value = currentConfig.updated(appName = appName, signInPromptMessage = signInPromptMessage)
    }

    /**
     * Persists the authentication data received from a successful sign-in flow.
     *
     * This function should be called after a user has successfully authenticated and
     * tokens have been obtained from the token endpoint. It stores the access token,
     * refresh token, and token expiry date in a secure, persistent storage
     * (e.g., EncryptedSharedPreferences) so that the user remains signed in
     * across app sessions. It also caches these values in memory for immediate use.
     *
     * @param accessToken The OAuth 2.0 access token used for authorizing API requests.
     *                    Passing null will clear the stored access token.
     * @param refreshToken The token used to obtain a new access token when the current one
     *                     expires. Passing null will clear the stored refresh token.
     * @param idToken A JSON Web Token (JWT) that contains the user's identity and profile information.
     *                It proves that the user has been authenticated. Passing null will clear the
     *                stored ID token.
     * @param expiryDate The future date and time at which the access token becomes invalid.
     *                   Passing null will clear the stored expiry date.
     *
     * Granted permissions are kept when the tokens belong to the session already signed in, so that refreshing a
     * token does not revoke them. Tokens identifying a different session — a second user signing in without an
     * intervening [clearAuthData] — drop them instead, since one user's consent cannot stand in for another's.
     */
    public fun saveAuthData(
        accessToken: String?,
        refreshToken: String?,
        idToken: String?,
        expiryDate: Date?,
        persist: Boolean = true,
    ) {
        val currentConfig = config ?: throw YouVersionNotConfiguredException()
        val isSameSession =
            YouVersionApi.sessionId(
                accessToken = currentConfig.accessToken,
                refreshToken = currentConfig.refreshToken,
                idToken = currentConfig.idToken,
            ) == YouVersionApi.sessionId(accessToken, refreshToken, idToken)

        writeAuthData(
            accessToken = accessToken,
            refreshToken = refreshToken,
            idToken = idToken,
            expiryDate = expiryDate,
            grantedPermissionValues =
                if (isSameSession) PlatformCoreKoinComponent.sessionRepository.grantedPermissionValues else emptySet(),
            refreshedSessionId = currentConfig.refreshedSessionId.takeIf { isSameSession },
            persist = persist,
        )
    }

    /**
     * Saves the tokens the SDK's own refresh returned for the session signed in as [sessionId], keeping that session's
     * identity and granted permissions even when the refresh rotated the refresh token. A refresh token is all that
     * names a session without an ID token, so without this a rotation would read as another user signing in. Saves
     * them as [saveAuthData] does instead when no session was signed in or another one signed in while the refresh ran.
     */
    internal fun saveRefreshedAuthData(
        sessionId: String?,
        accessToken: String?,
        refreshToken: String?,
        idToken: String?,
        expiryDate: Date?,
    ) {
        if (sessionId == null || YouVersionApi.currentSessionId != sessionId) {
            saveAuthData(accessToken, refreshToken, idToken, expiryDate)
            return
        }
        writeAuthData(
            accessToken = accessToken,
            refreshToken = refreshToken,
            idToken = idToken,
            expiryDate = expiryDate,
            grantedPermissionValues = PlatformCoreKoinComponent.sessionRepository.grantedPermissionValues,
            refreshedSessionId = sessionId,
            persist = true,
        )
    }

    /**
     * Writes auth data and granted permissions in a single configuration emission, so that
     * observers never see the two disagree.
     *
     * Permissions are carried as raw values rather than parsed ones so that a stored value this
     * SDK version does not recognize is preserved rather than dropped on every write.
     */
    private fun writeAuthData(
        accessToken: String?,
        refreshToken: String?,
        idToken: String?,
        expiryDate: Date?,
        grantedPermissionValues: Set<String>,
        refreshedSessionId: String?,
        persist: Boolean,
    ) {
        val currentConfig = config ?: throw YouVersionNotConfiguredException()

        _configState.value =
            currentConfig.updated(
                accessToken = accessToken,
                refreshToken = refreshToken,
                idToken = idToken,
                expiryDate = expiryDate,
                grantedPermissionValues = grantedPermissionValues,
                refreshedSessionId = refreshedSessionId,
            )

        if (persist) {
            val sessionRepository = PlatformCoreKoinComponent.sessionRepository
            sessionRepository.accessToken = accessToken
            sessionRepository.refreshToken = refreshToken
            sessionRepository.idToken = idToken
            sessionRepository.expiryDate = expiryDate
            sessionRepository.grantedPermissionValues = grantedPermissionValues
            sessionRepository.refreshedSessionId = refreshedSessionId
        }
    }

    /**
     * Clears all persisted user authentication data from the device.
     *
     * This function effectively signs the user out of the application. It removes the
     * access token, refresh token, expiry date, and granted permissions from both the
     * in-memory cache and the secure, persistent storage.
     *
     * Call this function when the user explicitly chooses to sign out. After this is
     * called, the user will need to go through the `signIn` flow again to
     * re-authenticate.
     *
     * Any permission-granting flow still in progress is forgotten along with the tokens, so signing out leaves no
     * trace of who was signed in. A grant whose callback arrives afterwards is dropped by [completePermissionGrant]
     * rather than landing on the next user.
     */
    public fun clearAuthData() {
        writeAuthData(
            accessToken = null,
            refreshToken = null,
            idToken = null,
            expiryDate = null,
            grantedPermissionValues = emptySet(),
            refreshedSessionId = null,
            persist = true,
        )
        PlatformCoreKoinComponent.sessionRepository.permissionGrantSessionId = null
    }

    /**
     * Records permissions the user has granted, merging them with any already held.
     *
     * Granted permissions are persisted separately from the auth tokens so that refreshing a token
     * does not revoke them, and are cleared by [clearAuthData] when the user signs out or by
     * [saveAuthData] when the tokens it is given identify a different user.
     *
     * @param permissions The raw values of the permissions the user granted, such as [YouVersionPermissions.HIGHLIGHTS].
     * @throws YouVersionNotConfiguredException If [configure] has not been called first.
     */
    public fun saveGrantedPermissionValues(permissions: Collection<String>) {
        val currentConfig = config ?: throw YouVersionNotConfiguredException()
        val sessionRepository = PlatformCoreKoinComponent.sessionRepository

        val mergedValues = sessionRepository.grantedPermissionValues + permissions
        sessionRepository.grantedPermissionValues = mergedValues

        _configState.value = currentConfig.updated(grantedPermissionValues = mergedValues)
    }

    /**
     * Records permissions the user has granted, merging them with any already held.
     *
     * @param permissions The permissions the user granted.
     * @throws YouVersionNotConfiguredException If [configure] has not been called first.
     */
    @Deprecated(
        "Use saveGrantedPermissionValues with raw String permission values instead.",
        ReplaceWith("saveGrantedPermissionValues(permissions.map { it.rawValue })"),
    )
    public fun saveGrantedPermissions(permissions: Collection<SignInWithYouVersionPermission>) {
        saveGrantedPermissionValues(permissions.map { it.rawValue })
    }

    /**
     * Records that a permission-granting flow is starting for the session signed in now, so the grant it produces can
     * be checked against the session that earned it. Call this immediately before sending the user off to grant.
     *
     * Paired with [completePermissionGrant] and meant only for the SDK's own permission flows, which live in
     * platform-ui and so cannot reach an `internal` declaration here.
     *
     * @throws YouVersionNotConfiguredException If [configure] has not been called first.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public fun beginPermissionGrant() {
        config ?: throw YouVersionNotConfiguredException()
        PlatformCoreKoinComponent.sessionRepository.permissionGrantSessionId = YouVersionApi.currentSessionId
    }

    /**
     * Persists [permissions] only when the session that called [beginPermissionGrant] is still the one signed in, so
     * that a user cannot inherit consent another user gave.
     *
     * The comparison survives process death, since [beginPermissionGrant] records to storage — the granting flow
     * leaves the app for a browser, and the callback can arrive in a freshly created process. A grant with no
     * recorded flow behind it, or one arriving with nobody signed in, is dropped rather than attributed to whoever
     * happens to be signed in: the record is only absent when it was never written or a sign-out cleared it, and
     * neither says the granting user is still here.
     *
     * Paired with [beginPermissionGrant] and meant only for the SDK's own permission flows, which live in
     * platform-ui and so cannot reach an `internal` declaration here.
     *
     * @param permissions The raw values of the permissions the user granted.
     * @return Whether they were persisted.
     * @throws YouVersionNotConfiguredException If [configure] has not been called first.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public fun completePermissionGrant(permissions: Collection<String>): Boolean {
        config ?: throw YouVersionNotConfiguredException()
        val startingSessionId = PlatformCoreKoinComponent.sessionRepository.permissionGrantSessionId
        if (startingSessionId == null || startingSessionId != YouVersionApi.currentSessionId) return false
        saveGrantedPermissionValues(permissions)
        return true
    }

    /**
     * Resets the configuration state to its initial uninitialized state.
     *
     * This is intended for use in tests only.
     */
    internal fun reset() {
        _configState.value = null
    }

    /**
     * Updates the [apiHost] to be used by the SDK.
     *
     * @param apiHost The new apiHost to be used by the SDK
     * @throws YouVersionNotConfiguredException If [configure] has not been called first.
     */
    public fun setApiHost(apiHost: String) {
        val currentConfig = config ?: throw YouVersionNotConfiguredException()
        _configState.value = currentConfig.updated(apiHost = apiHost)
    }
}

public class Config
    @PlatformInternalApi
    constructor(
        public val appKey: String?,
        public val authCallback: String,
        public val apiHost: String,
        public val hostEnv: String?,
        public val installId: String?,
        public val accessToken: String?,
        public val refreshToken: String?,
        public val idToken: String?,
        public val expiryDate: Date?,
        public val permittedLanguageTags: Set<String>? = null,
        public val permittedVersionIds: Set<Int>? = null,
        public val excludedVersionIds: Set<Int> = emptySet(),
        public val grantedPermissionValues: Set<String> = emptySet(),
        public val isSignInEnabled: Boolean = true,
        public val appName: String? = null,
        public val signInPromptMessage: String? = null,
        /** The session these tokens were refreshed from by the SDK's own refresh, which they keep as their identity. */
        internal val refreshedSessionId: String? = null,
    ) {
        public val isSignedIn: Boolean = accessToken != null

        /** The granted permissions this SDK version names, without the values it does not. */
        @Deprecated("Use grantedPermissionValues instead.", ReplaceWith("grantedPermissionValues"))
        public val grantedPermissions: Set<SignInWithYouVersionPermission>
            get() = grantedPermissionValues.mapNotNull { SignInWithYouVersionPermission.fromRawValue(it) }.toSet()

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Config) return false
            return appKey == other.appKey &&
                authCallback == other.authCallback &&
                apiHost == other.apiHost &&
                hostEnv == other.hostEnv &&
                installId == other.installId &&
                accessToken == other.accessToken &&
                refreshToken == other.refreshToken &&
                idToken == other.idToken &&
                expiryDate == other.expiryDate &&
                permittedLanguageTags == other.permittedLanguageTags &&
                permittedVersionIds == other.permittedVersionIds &&
                excludedVersionIds == other.excludedVersionIds &&
                grantedPermissionValues == other.grantedPermissionValues &&
                isSignInEnabled == other.isSignInEnabled &&
                appName == other.appName &&
                signInPromptMessage == other.signInPromptMessage &&
                refreshedSessionId == other.refreshedSessionId
        }

        override fun hashCode(): Int {
            var result = appKey.hashCode()
            result = 31 * result + authCallback.hashCode()
            result = 31 * result + apiHost.hashCode()
            result = 31 * result + hostEnv.hashCode()
            result = 31 * result + installId.hashCode()
            result = 31 * result + accessToken.hashCode()
            result = 31 * result + refreshToken.hashCode()
            result = 31 * result + idToken.hashCode()
            result = 31 * result + expiryDate.hashCode()
            result = 31 * result + permittedLanguageTags.hashCode()
            result = 31 * result + permittedVersionIds.hashCode()
            result = 31 * result + excludedVersionIds.hashCode()
            result = 31 * result + grantedPermissionValues.hashCode()
            result = 31 * result + isSignInEnabled.hashCode()
            result = 31 * result + appName.hashCode()
            result = 31 * result + signInPromptMessage.hashCode()
            result = 31 * result + refreshedSessionId.hashCode()
            return result
        }

        override fun toString(): String =
            "Config(appKey=${appKey.redacted()}, authCallback=$authCallback, apiHost=$apiHost, hostEnv=$hostEnv, " +
                "installId=$installId, accessToken=${accessToken.redacted()}, " +
                "refreshToken=${refreshToken.redacted()}, idToken=${idToken.redacted()}, " +
                "expiryDate=$expiryDate, permittedLanguageTags=$permittedLanguageTags, " +
                "permittedVersionIds=$permittedVersionIds, excludedVersionIds=$excludedVersionIds, " +
                "grantedPermissionValues=$grantedPermissionValues, isSignInEnabled=$isSignInEnabled, " +
                "appName=$appName, signInPromptMessage=$signInPromptMessage)"

        private fun String?.redacted(): String? = this?.let { "<redacted>" }
    }

private fun Config.updated(
    apiHost: String = this.apiHost,
    accessToken: String? = this.accessToken,
    refreshToken: String? = this.refreshToken,
    idToken: String? = this.idToken,
    expiryDate: Date? = this.expiryDate,
    grantedPermissionValues: Set<String> = this.grantedPermissionValues,
    appName: String? = this.appName,
    signInPromptMessage: String? = this.signInPromptMessage,
    refreshedSessionId: String? = this.refreshedSessionId,
): Config =
    Config(
        appKey = appKey,
        authCallback = authCallback,
        apiHost = apiHost,
        hostEnv = hostEnv,
        installId = installId,
        accessToken = accessToken,
        refreshToken = refreshToken,
        idToken = idToken,
        expiryDate = expiryDate,
        permittedLanguageTags = permittedLanguageTags,
        permittedVersionIds = permittedVersionIds,
        excludedVersionIds = excludedVersionIds,
        grantedPermissionValues = grantedPermissionValues,
        isSignInEnabled = isSignInEnabled,
        appName = appName,
        signInPromptMessage = signInPromptMessage,
        refreshedSessionId = refreshedSessionId,
    )
