package com.youversion.platform.core.organizations.api

import com.youversion.platform.core.organizations.models.Organization

/**
 * Fetches the organizations, such as publishers, behind Bible versions. Reach it through
 * [com.youversion.platform.core.api.YouVersionApi.organizations].
 */
public interface OrganizationsApi {
    /**
     * Retrieves organizations, asking the platform for those associated with the Bible version [bibleVersionId].
     * Only the first page of results is returned.
     *
     * @param bibleVersionId The id of the Bible version whose organizations to fetch.
     * @return The [Organization]s on the first page of results.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun organizations(bibleVersionId: Int): List<Organization>

    /**
     * Retrieves the [Organization] identified by [organizationId], such as a
     * [com.youversion.platform.core.bibles.models.BibleVersion.organizationId].
     *
     * @param organizationId The organization's id.
     * @return The [Organization] matching [organizationId].
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun organization(organizationId: String): Organization
}
