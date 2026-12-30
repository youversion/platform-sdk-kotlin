package com.youversion.platform.ui.tabs

import androidx.compose.runtime.Immutable
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.ui.dataexchange.DataExchangeResult
import com.youversion.platform.ui.dataexchange.DataExchangeStatus
import java.util.Locale

/**
 * What the Profile tab shows for the signed-in user.
 *
 * @property name The user's name, or a placeholder when the account has none.
 * @property email The user's email address, or a placeholder when the account has none.
 * @property avatarUrl The URL of the user's profile picture, or `null` when the account has none.
 * @property grantedPermissions The labels of the permissions the user granted, in alphabetical order.
 * @property showsRequestHighlights Whether to offer the highlights permission, which the user has not granted.
 */
@Immutable
internal data class ProfileAccount(
    val name: String,
    val email: String,
    val avatarUrl: String?,
    val grantedPermissions: List<String>,
    val showsRequestHighlights: Boolean,
)

/**
 * Builds what the Profile tab shows, or `null` when no user is signed in.
 *
 * @param isSignedIn Whether a user is signed in.
 * @param userName The user's name. Missing and blank names get a placeholder.
 * @param userEmail The user's email address. Missing and blank addresses get a placeholder.
 * @param avatarUrl The URL of the user's profile picture. A protocol-relative URL gets the `https` scheme.
 * @param grantedPermissionValues The raw values of the permissions the user granted.
 */
internal fun buildProfileAccount(
    isSignedIn: Boolean,
    userName: String?,
    userEmail: String?,
    avatarUrl: String?,
    grantedPermissionValues: Set<String>,
): ProfileAccount? {
    if (!isSignedIn) return null
    return ProfileAccount(
        name = userName.trimmedOrNull() ?: "(no name)",
        email = userEmail.trimmedOrNull() ?: "(no email)",
        avatarUrl = avatarUrl.trimmedOrNull()?.let { if (it.startsWith("//")) "https:$it" else it },
        grantedPermissions = grantedPermissionLabels(grantedPermissionValues),
        showsRequestHighlights = YouVersionPermissions.HIGHLIGHTS !in grantedPermissionValues,
    )
}

/**
 * Labels each granted permission for display, such as "Read notes" for `read_notes`, without duplicates and in
 * alphabetical order.
 *
 * @param grantedPermissionValues The raw values of the permissions the user granted. Blank values are skipped.
 */
internal fun grantedPermissionLabels(grantedPermissionValues: Set<String>): List<String> =
    grantedPermissionValues
        .mapNotNull { it.trimmedOrNull() }
        .map { value ->
            if (value == YouVersionPermissions.OPENID) {
                "OpenID"
            } else {
                value.replace('_', ' ').replaceFirstChar { it.uppercase(Locale.ROOT) }
            }
        }.distinct()
        .sorted()

/**
 * Explains why a request for the highlights permission did not grant it, or `null` when there is nothing to explain
 * because the user granted it or backed out.
 *
 * @param result How the request ended, or `null` when it could not start.
 */
internal fun highlightsDataExchangeMessage(result: DataExchangeResult?): String? =
    when (val status = result?.status) {
        null, DataExchangeStatus.NotStarted -> {
            "Highlights permission failed: the request couldn't start."
        }

        DataExchangeStatus.Granted -> {
            if (result.grants(YouVersionPermissions.HIGHLIGHTS)) {
                null
            } else {
                "Highlights permission was not granted."
            }
        }

        DataExchangeStatus.Cancelled -> {
            null
        }

        DataExchangeStatus.Missing -> {
            "Highlights permission failed: no status was returned."
        }

        is DataExchangeStatus.Unknown -> {
            "Highlights permission failed: unknown status \"${status.rawValue}\"."
        }
    }

private fun String?.trimmedOrNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
