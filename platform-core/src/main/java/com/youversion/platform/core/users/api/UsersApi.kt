package com.youversion.platform.core.users.api

import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.users.model.SignInWithYouVersionResult
import com.youversion.platform.core.users.model.YouVersionUserInfo

/**
 * The signed-in user's identity, and the steps of signing in, refreshing tokens, and signing out. Reach it through
 * [com.youversion.platform.core.api.YouVersionApi.users].
 */
public interface UsersApi {
    /**
     * The signed-in user's YouVersion user ID, read from the `sub` claim of
     * [YouVersionPlatformConfiguration.idToken]. `null` when there is no ID token or it has no such claim.
     */
    public val currentUserId: String?
        get() = currentIdClaims?.get("sub") as? String

    /**
     * The signed-in user's name, read from the `name` claim of [YouVersionPlatformConfiguration.idToken]. `null`
     * when there is no ID token or it has no such claim.
     */
    public val currentUserName: String?
        get() = currentIdClaims?.get("name") as? String

    /**
     * The signed-in user's email address, read from the `email` claim of
     * [YouVersionPlatformConfiguration.idToken]. `null` when there is no ID token or it has no such claim.
     */
    public val currentUserEmail: String?
        get() = currentIdClaims?.get("email") as? String

    /**
     * The URL of the signed-in user's profile picture, read from the `picture` claim of
     * [YouVersionPlatformConfiguration.idToken]. `null` when there is no ID token or it has no such claim.
     */
    public val currentUserProfilePicture: String?
        get() = currentIdClaims?.get("picture") as? String

    /**
     * A computed property that decodes and returns the claims from the currently stored ID token.
     *
     * @return A map of claims if an ID token exists and can be successfully decoded, otherwise `null`.
     */
    private val currentIdClaims: Map<String, Any?>?
        get() {
            val idToken = YouVersionPlatformConfiguration.idToken ?: return null
            return decodeJWT(idToken)
        }

    /**
     * Signs the user out by clearing the stored tokens and granted permissions, as
     * [YouVersionPlatformConfiguration.clearAuthData] does.
     */
    public fun signOut()

    /**
     * Not implemented yet: the SDK's implementation always throws.
     *
     * @param accessToken An access token.
     * @return Never returns in the SDK's implementation.
     * @throws NotImplementedError always, in the SDK's implementation.
     */
    public suspend fun userInfo(accessToken: String?): YouVersionUserInfo

    /**
     * Completes a sign-in: checks [state], forwards the callback to the YouVersion Platform to obtain an
     * authorization code, exchanges that code for tokens, and checks the ID token's nonce. Stores nothing: pass the
     * tokens to [YouVersionPlatformConfiguration.saveAuthData], then the result's
     * [SignInWithYouVersionResult.permissionValues] to [YouVersionPlatformConfiguration.saveGrantedPermissionValues].
     *
     * @param callbackUri The full redirect URI the sign-in page returned to the app.
     * @param state The `state` sent with the authorization request.
     * @param codeVerifier The PKCE code verifier generated for the authorization request.
     * @param redirectUri The redirect URI sent with the authorization request.
     * @param nonce The nonce sent with the authorization request.
     * @return The tokens, the granted permissions, and the user's identity from the ID token.
     * @throws IllegalStateException if [callbackUri] does not carry [state], or the ID token's nonce is not [nonce].
     * @throws Exception if the server does not answer the redirect with a `302` carrying a `Location` header, or
     *     that location has no authorization code. Network errors and responses that cannot be decoded also escape.
     */
    public suspend fun getSignInResult(
        callbackUri: String,
        state: String,
        codeVerifier: String,
        redirectUri: String,
        nonce: String,
    ): SignInWithYouVersionResult

    /**
     * Obtains a new access token with the stored refresh token, and stores nothing. To refresh and store while
     * keeping the session's granted permissions, use [com.youversion.platform.core.api.YouVersionApi.hasValidToken].
     * Passing the result to [YouVersionPlatformConfiguration.saveAuthData] instead drops those permissions when no ID
     * token names the user and the refresh token changed, because the new tokens then identify a new session.
     *
     * @return The new access token, refresh token and expiry date, with the stored ID token. Its
     *     [SignInWithYouVersionResult.permissionValues] is empty and its user details are `null`.
     * @throws IllegalStateException if there is no stored refresh token or no configured app key.
     * @throws Exception if the request fails or the response cannot be decoded, including when the server rejects
     *     the refresh token.
     */
    public suspend fun performRefresh(): SignInWithYouVersionResult

    /**
     * Reads the claims in a JSON Web Token's payload without verifying its signature. Each claim's value is its
     * text, or `null` for a JSON `null`.
     *
     * @param token The JSON Web Token, such as [YouVersionPlatformConfiguration.idToken].
     * @return The claims, or an empty map when [token] cannot be decoded or a claim's value is an object or array.
     */
    public fun decodeJWT(token: String): Map<String, Any?>
}
