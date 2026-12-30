package com.youversion.platform.core.utilities.exceptions

/**
 * The content of a Bible version could not be provided. The message is the [reason]'s name in lowercase.
 *
 * @property reason Why the content could not be provided.
 */
public class BibleVersionApiException(
    public val reason: Reason,
    cause: Exception? = null,
) : Exception(reason.toString().lowercase(), cause) {
    /** Why the content of a Bible version could not be provided. */
    public enum class Reason {
        /** The content could not be downloaded. */
        CANNOT_DOWNLOAD,

        /** The downloaded content is not valid. */
        INVALID_DOWNLOAD,

        /** The app is not permitted to use the Bible version. */
        NOT_PERMITTED,

        /** The server's response is not valid. */
        INVALID_RESPONSE,
    }
}
