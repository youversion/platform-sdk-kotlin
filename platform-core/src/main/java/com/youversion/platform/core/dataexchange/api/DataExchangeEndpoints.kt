package com.youversion.platform.core.dataexchange.api

import co.touchlab.kermit.Logger
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionNetworkException
import com.youversion.platform.core.api.buildYouVersionUrlString
import com.youversion.platform.core.api.failureException
import com.youversion.platform.core.api.parameter
import com.youversion.platform.core.dataexchange.models.DataExchangeToken
import com.youversion.platform.core.users.model.SignInWithYouVersionPermission
import com.youversion.platform.core.utilities.koin.PlatformCoreKoinComponent
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.path
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray

/**
 * The SDK's [DataExchangeApi], available as [com.youversion.platform.core.api.YouVersionApi.dataExchange], plus the
 * URL of the permission page.
 */
public object DataExchangeEndpoints : DataExchangeApi {
    private val httpClient: HttpClient
        get() = PlatformCoreKoinComponent.httpClient

    // ----- Data Exchange URLs

    /**
     * The URL that mints a short-lived data exchange token.
     *
     * Note the app key is passed as `app-key` here but as `app_key` on [dataExchangeUrl]; the two spellings mirror
     * the server's own inconsistency rather than correcting it.
     */
    private fun dataExchangeTokenUrl(appKey: String): String =
        buildYouVersionUrlString {
            path("/data-exchange/token")
            parameter("app-key", appKey)
        }

    /**
     * The permission page the user is sent to, authorized by [token].
     *
     * The page redirects back to the app's callback URL configured in the YouVersion developer console when the
     * flow ends; the redirect target is not passed here.
     */
    public fun dataExchangeUrl(
        token: String,
        appKey: String,
    ): String =
        buildYouVersionUrlString {
            path("/data-exchange")
            parameter("token", token)
            parameter("app_key", appKey)
            parameter("x-yvp-app-key", appKey)
        }

    // ----- Data Exchange API
    override suspend fun dataExchangeTokenWithPermissionValues(permissions: Collection<String>): DataExchangeToken {
        if (YouVersionPlatformConfiguration.accessToken == null) {
            throw YouVersionNetworkException(YouVersionNetworkException.Reason.MISSING_AUTHENTICATION)
        }
        val appKey =
            YouVersionPlatformConfiguration.appKey
                ?: throw YouVersionNetworkException(YouVersionNetworkException.Reason.MISSING_AUTHENTICATION)

        val response =
            httpClient.post(dataExchangeTokenUrl(appKey)) {
                contentType(ContentType.Application.Json)
                setBody(tokenRequestBody(permissions))
            }

        if (response.status == HttpStatusCode.Unauthorized) {
            Logger.w { "error 401: unauthorized. The user is signed out or their access token has expired" }
            throw response.failureException(YouVersionNetworkException.Reason.MISSING_AUTHENTICATION)
        }

        if (response.status == HttpStatusCode.Forbidden) {
            Logger.w { "Data exchange token request was not permitted for the signed-in user" }
            throw response.failureException(YouVersionNetworkException.Reason.NOT_PERMITTED)
        }

        if (response.status != HttpStatusCode.Created) {
            Logger.w { "Data exchange token request failed with status ${response.status.value}" }
            throw response.failureException()
        }

        return response.body()
    }

    @Deprecated(
        "Use dataExchangeTokenWithPermissionValues with raw String permission values instead.",
        ReplaceWith("dataExchangeTokenWithPermissionValues(permissions.map { it.rawValue })"),
    )
    override suspend fun dataExchangeToken(permissions: Set<SignInWithYouVersionPermission>): DataExchangeToken =
        dataExchangeTokenWithPermissionValues(permissions.map { it.rawValue })

    private fun tokenRequestBody(permissions: Collection<String>): JsonObject =
        buildJsonObject {
            putJsonArray("requested_permissions") {
                permissions.distinct().sorted().forEach { add(it) }
            }
        }
}
