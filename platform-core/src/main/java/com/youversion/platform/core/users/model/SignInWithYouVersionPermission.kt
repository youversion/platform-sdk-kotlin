package com.youversion.platform.core.users.model

/**
 * A permission an app asks the user to grant. Replaced by the raw values in [YouVersionPermissions].
 *
 * @property rawValue The permission's value as the YouVersion Platform spells it, such as `"openid"`.
 */
@Deprecated("Use the raw String permission values in YouVersionPermissions instead.")
public enum class SignInWithYouVersionPermission(
    public val rawValue: String,
) {
    /** The user's identity. Always requested when signing in. Same as [YouVersionPermissions.OPENID]. */
    OPENID("openid"),

    /** The user's name and profile picture. Same as [YouVersionPermissions.PROFILE]. */
    PROFILE("profile"),

    /** The user's email address. Same as [YouVersionPermissions.EMAIL]. */
    EMAIL("email"),

    /** Reading and writing the user's Bible highlights. Same as [YouVersionPermissions.HIGHLIGHTS]. */
    HIGHLIGHTS("highlights"),
    ;

    /** Looks up a permission by its raw value. */
    public companion object {
        /**
         * The permission matching [rawValue], or `null` when no permission matches.
         *
         * Values the SDK does not recognize resolve to `null` rather than failing, so a permission
         * introduced server-side does not break older clients.
         *
         * @param rawValue The raw value to resolve.
         */
        public fun fromRawValue(rawValue: String): SignInWithYouVersionPermission? =
            entries.find {
                it.rawValue ==
                    rawValue
            }
    }
}
