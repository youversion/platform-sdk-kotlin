package com.youversion.platform.core.highlights.api

import com.youversion.platform.core.highlights.models.Highlight

/**
 * Creates, reads, recolors and deletes the signed-in user's highlights. Reach it through
 * [com.youversion.platform.core.api.YouVersionApi.highlights].
 */
public interface HighlightsApi {
    /**
     * Creates a new Bible highlight on YouVersion.
     *
     * This function creates a highlight for the specified passage using the provided parameters.
     *
     * @param versionId: The ID of the Bible version.
     * @param passageId: The passage identifier (e.g., "JHN.5.1").
     * @param color: The hex color code for the highlight (e.g., "eeeeff").
     * @return: A boolean indicating whether the highlight was successfully created.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] with reason
     *         [com.youversion.platform.core.api.YouVersionNetworkException.Reason.NOT_PERMITTED] when the user
     *         is not permitted to write highlights. Such a request will not succeed on retry.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun createHighlight(
        versionId: Int,
        passageId: String,
        color: String,
    ): Boolean

    /**
     * Retrieves highlights for a specific Bible chapter from YouVersion.
     *
     * This function fetches highlights for the chapter identified by the provided `passageId` and `versionId`
     * for the authenticated user.
     *
     * A valid `YouVersionPlatformConfiguration.appKey` must be set before calling this function.
     *
     * @param versionId: The ID of the Bible version to fetch highlights for.
     * @param passageId: The passage identifier (e.g., "JHN.5").
     * @return The user's highlights in the specified chapter, empty when the chapter holds none.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] with reason
     *         [com.youversion.platform.core.api.YouVersionNetworkException.Reason.NOT_PERMITTED] when the user has not
     *         granted this app access to their highlights. This applies to the whole account rather than to the
     *         requested chapter, and will not succeed on retry.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] with reason
     *         [com.youversion.platform.core.api.YouVersionNetworkException.Reason.MISSING_AUTHENTICATION] when the
     *         request was not authenticated, which a sign-in or token refresh may resolve. A failure is reported rather
     *         than an empty chapter so that callers caching the result do not mistake it for the server reporting that
     *         the chapter holds no highlights.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun highlights(
        versionId: Int,
        passageId: String,
    ): List<Highlight>

    /**
     * Updates an existing Bible highlight on YouVersion.
     *
     * This function updates the color of an existing highlight for the specified passage.
     *
     * @param versionId: The ID of the Bible version.
     * @param passageId: The passage identifier (e.g., "JHN.5.1").
     * @param color: The new hex color code for the highlight (e.g., "eeeeff").
     * @return: A boolean indicating whether the highlight was successfully updated.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] with reason
     *         [com.youversion.platform.core.api.YouVersionNetworkException.Reason.NOT_PERMITTED] when the user
     *         is not permitted to write highlights. Such a request will not succeed on retry.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun updateHighlight(
        versionId: Int,
        passageId: String,
        color: String,
    ): Boolean

    /**
     * Deletes a Bible highlight from YouVersion.
     *
     * This function removes the highlight for the specified passage.
     * A valid `YouVersionPlatformConfiguration.appKey` must be set before calling this function.
     *
     * @param versionId: The ID of the Bible version.
     * @param passageId: The passage identifier (e.g., "JHN.5.1").
     * @return: A boolean indicating whether the highlight was successfully deleted.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] with reason
     *         [com.youversion.platform.core.api.YouVersionNetworkException.Reason.NOT_PERMITTED] when the user
     *         is not permitted to write highlights. Such a request will not succeed on retry.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun deleteHighlight(
        versionId: Int,
        passageId: String,
    ): Boolean
}
