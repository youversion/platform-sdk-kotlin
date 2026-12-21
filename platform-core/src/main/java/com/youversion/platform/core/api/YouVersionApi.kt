package com.youversion.platform.core.api

import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.api.AudioBiblesEndpoints
import com.youversion.platform.core.bibles.api.BiblesApi
import com.youversion.platform.core.bibles.api.BiblesEndpoints
import com.youversion.platform.core.dataexchange.api.DataExchangeApi
import com.youversion.platform.core.dataexchange.api.DataExchangeEndpoints
import com.youversion.platform.core.highlights.api.HighlightsApi
import com.youversion.platform.core.highlights.api.HighlightsEndpoints
import com.youversion.platform.core.languages.api.LanguagesApi
import com.youversion.platform.core.languages.api.LanguagesEndpoints
import com.youversion.platform.core.notes.api.NotesApi
import com.youversion.platform.core.notes.api.NotesEndpoints
import com.youversion.platform.core.organizations.api.OrganizationsApi
import com.youversion.platform.core.organizations.api.OrganizationsEndpoints
import com.youversion.platform.core.search.api.SearchApi
import com.youversion.platform.core.search.api.SearchEndpoints
import com.youversion.platform.core.users.api.UsersApi
import com.youversion.platform.core.users.api.UsersEndpoints
import com.youversion.platform.core.users.model.SignInWithYouVersionPermission
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.core.verseimages.api.VerseImagesApi
import com.youversion.platform.core.verseimages.api.VerseImagesEndpoints
import com.youversion.platform.core.videos.api.VideosApi
import com.youversion.platform.core.videos.api.VideosEndpoints
import com.youversion.platform.core.votd.api.VotdApi
import com.youversion.platform.core.votd.api.VotdEndpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Date

/**
 * The entry point to the YouVersion Platform API clients, and to the signed-in session's state. Call
 * [YouVersionPlatformConfiguration.configure] before making any request.
 */
public object YouVersionApi {
    /** The Audio Bible catalog, each recording's indexed books and chapters, and its playable chapters. */
    public val audioBibles: AudioBiblesApi = AudioBiblesEndpoints

    /** Bible versions, their books, chapters and verses, and passages of scripture. */
    public val bible: BiblesApi = BiblesEndpoints

    /** Tokens for the data exchange flow, through which a signed-in user grants a permission after signing in. */
    public val dataExchange: DataExchangeApi = DataExchangeEndpoints

    /** Creating, reading, updating, and deleting the signed-in user's highlights. */
    public val highlights: HighlightsApi = HighlightsEndpoints

    /** The languages the YouVersion Platform supports. */
    public val languages: LanguagesApi = LanguagesEndpoints

    /** Creating, reading, updating, and deleting the signed-in user's notes. */
    public val notes: NotesApi = NotesEndpoints

    /** Organizations, looked up by id or by a Bible version. */
    public val organizations: OrganizationsApi = OrganizationsEndpoints

    /** Search for verses, topics, images, and videos, and suggested and trending queries. */
    public val search: SearchApi = SearchEndpoints

    /** The signed-in user's identity, sign-in, token refresh, and sign-out. */
    public val users: UsersApi = UsersEndpoints

    /** Verse images. */
    public val verseImages: VerseImagesApi = VerseImagesEndpoints

    /** Videos and video playlists. */
    public val videos: VideosApi = VideosEndpoints

    /** The Verse of the Day. */
    public val votd: VotdApi = VotdEndpoints

    /** Whether a user is signed in. Same as [YouVersionPlatformConfiguration.isSignedIn]. */
    public val isSignedIn: Boolean
        get() = YouVersionPlatformConfiguration.isSignedIn

    /**
     * Identifies the session the SDK is signed in to, or `null` when signed out. The value is opaque and only
     * meaningful compared against another read of this property.
     *
     * Bind stored state to this rather than to [UsersApi.currentUserId] when it must not carry across a change of
     * user: an account is nameable only when an ID token is present, so two sessions for different users can both
     * report no account. Those fall back to a token digest, taken over the refresh token where one exists so that
     * refreshing an access token does not read as a new user. Tokens the SDK's own refresh obtained keep the id of the
     * session they were refreshed from, so a refresh that rotates the refresh token does not read as a new user either.
     *
     * The three tokens are read from one configuration snapshot rather than one property at a time, so a sign-in
     * landing mid-read cannot produce an id built from two sessions' tokens — which could name the outgoing user
     * while the digest covers the incoming one, and so read as unchanged to a caller checking for a change.
     */
    public val currentSessionId: String?
        get() =
            YouVersionPlatformConfiguration.configState.value?.let {
                it.refreshedSessionId ?: sessionId(
                    accessToken = it.accessToken,
                    refreshToken = it.refreshToken,
                    idToken = it.idToken,
                )
            }

    /**
     * Identifies the session the given tokens belong to, by the same rules as [currentSessionId], without requiring
     * them to be the ones the SDK is configured with. This allows incoming tokens to be compared against the current
     * ones before they are stored.
     */
    internal fun sessionId(
        accessToken: String?,
        refreshToken: String?,
        idToken: String?,
    ): String? {
        if (accessToken == null) return null
        accountId(idToken)?.let { return "user:$it" }
        return "token:${(refreshToken ?: accessToken).sha256()}"
    }

    /**
     * Reads the account an ID token was issued for from its `sub` claim. Returns `null` when there is no account to
     * read: no token was given, or the one given cannot be decoded.
     */
    internal fun accountId(idToken: String?): String? = idToken?.let { users.decodeJWT(it)["sub"] as? String }

    /**
     * Whether the signed-in user has granted the given permission to this app.
     *
     * @param permission The raw value of the permission to check, such as [YouVersionPermissions.READ_NOTES].
     * @return `true` if the user has granted the permission, `false` otherwise.
     */
    public fun hasPermission(permission: String): Boolean =
        YouVersionPlatformConfiguration.grantedPermissionValues.contains(permission)

    /**
     * Whether the signed-in user has granted the given permission to this app.
     *
     * @param permission The permission to check.
     * @return `true` if the user has granted the permission, `false` otherwise.
     */
    @Deprecated(
        "Use hasPermission with a raw String permission value instead.",
        ReplaceWith("hasPermission(permission.rawValue)"),
    )
    public fun hasPermission(permission: SignInWithYouVersionPermission): Boolean = hasPermission(permission.rawValue)

    /**
     * Checks if the current access token is valid. If the token is expired or close to
     * expiring, it will attempt to refresh it using the stored refresh token.
     *
     * @return Whether a valid token exists or was successfully refreshed.
     * @throws CancellationException if the calling coroutine is cancelled. Any other failure to refresh returns
     *     `false` instead.
     */
    public suspend fun hasValidToken(): Boolean {
        val expiryDate = YouVersionPlatformConfiguration.expiryDate ?: return false

        val thirtySecondsFromNow = Date(System.currentTimeMillis() + 30_000L)
        if (expiryDate.after(thirtySecondsFromNow)) {
            return true
        }

        val sessionId = currentSessionId
        return try {
            val result = users.performRefresh()

            YouVersionPlatformConfiguration.saveRefreshedAuthData(
                sessionId = sessionId,
                accessToken = result.accessToken,
                refreshToken = result.refreshToken,
                idToken = result.idToken,
                expiryDate = result.expiryDate,
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}

private fun String.sha256(): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(toByteArray())
        .joinToString("") { "%02x".format(it) }
