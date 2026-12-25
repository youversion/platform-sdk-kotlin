package com.youversion.platform.core.users.model

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A YouVersion user's profile.
 *
 * @property firstName The user's first name, from the `first_name` field, or `null` when absent.
 * @property lastName The user's last name, from the `last_name` field, or `null` when absent.
 * @property userId The user's YouVersion user ID, from the `id` field, or `null` when absent.
 * @property avatarUrlFormat The user's avatar URL template, from the `avatar_url` field, or `null` when absent. It
 *     can be protocol-relative and contain `{width}` and `{height}` placeholders; [avatarUrl] resolves both.
 */
@Serializable
public class YouVersionUserInfo
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.FIRST_NAME) public val firstName: String? = null,
        @SerialName(CodingKey.LAST_NAME) public val lastName: String? = null,
        @SerialName(CodingKey.USER_ID) public val userId: String? = null,
        @SerialName(CodingKey.AVATAR_URL_FORMAT) public val avatarUrlFormat: String? = null,
    ) {
        private object CodingKey {
            const val FIRST_NAME = "first_name"
            const val LAST_NAME = "last_name"
            const val USER_ID = "id"
            const val AVATAR_URL_FORMAT = "avatar_url"
        }

        /**
         * The URL of the user's avatar at 200 by 200 pixels, built from [avatarUrlFormat] by filling in `{width}` and
         * `{height}` and adding `https:` to a protocol-relative URL. `null` when [avatarUrlFormat] is `null` or blank.
         */
        public val avatarUrl: String?
            get() {
                var urlString = avatarUrlFormat?.takeIf { it.isNotBlank() } ?: return null

                if (urlString.startsWith("//")) {
                    urlString = "https:$urlString"
                }
                urlString = urlString.replace("{width}", "200")
                urlString = urlString.replace("{height}", "200")
                return urlString
            }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is YouVersionUserInfo) return false
            return firstName == other.firstName &&
                lastName == other.lastName &&
                userId == other.userId &&
                avatarUrlFormat == other.avatarUrlFormat
        }

        override fun hashCode(): Int {
            var result = firstName.hashCode()
            result = 31 * result + lastName.hashCode()
            result = 31 * result + userId.hashCode()
            result = 31 * result + avatarUrlFormat.hashCode()
            return result
        }

        override fun toString(): String =
            "YouVersionUserInfo(firstName=$firstName, lastName=$lastName, userId=$userId, " +
                "avatarUrlFormat=$avatarUrlFormat)"

        /** Sample values. */
        public companion object {
            /** A sample user, John Smith with user ID `12345` and no avatar, for Compose previews and tests. */
            public val preview: YouVersionUserInfo
                get() =
                    YouVersionUserInfo(
                        firstName = "John",
                        lastName = "Smith",
                        userId = "12345",
                        avatarUrlFormat = null,
                    )
        }
    }
