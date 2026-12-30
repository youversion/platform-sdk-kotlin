package com.youversion.platform.ui.tabs

import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.ui.dataexchange.DataExchangeResult
import com.youversion.platform.ui.dataexchange.DataExchangeStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(PlatformInternalApi::class)
class ProfilePresentationTest {
    private fun account(
        userName: String? = "Jordan Smith",
        userEmail: String? = "jordan@example.com",
        avatarUrl: String? = null,
        grantedPermissionValues: Set<String> = emptySet(),
    ) = assertNotNull(
        buildProfileAccount(
            isSignedIn = true,
            userName = userName,
            userEmail = userEmail,
            avatarUrl = avatarUrl,
            grantedPermissionValues = grantedPermissionValues,
        ),
    )

    private fun message(
        status: DataExchangeStatus,
        grantedPermissionValues: List<String> = emptyList(),
    ) = highlightsDataExchangeMessage(DataExchangeResult(status, grantedPermissionValues))

    @Test
    fun `a signed-out user has no account, whatever details remain`() {
        assertNull(
            buildProfileAccount(
                isSignedIn = false,
                userName = "Jordan Smith",
                userEmail = "jordan@example.com",
                avatarUrl = "https://example.com/avatar.png",
                grantedPermissionValues = setOf("profile", "highlights"),
            ),
        )
    }

    @Test
    fun `a signed-in user's details are shown`() {
        assertEquals(
            ProfileAccount(
                name = "Jordan Smith",
                email = "jordan@example.com",
                avatarUrl = "https://example.com/avatar.png",
                grantedPermissions = listOf("Email", "Profile"),
                showsRequestHighlights = true,
            ),
            account(
                avatarUrl = "https://example.com/avatar.png",
                grantedPermissionValues = setOf("profile", "email"),
            ),
        )
    }

    @Test
    fun `a missing name and email get placeholders`() {
        assertEquals("(no name)", account(userName = null).name)
        assertEquals("(no email)", account(userEmail = null).email)
    }

    @Test
    fun `a blank name and email get placeholders`() {
        assertEquals("(no name)", account(userName = "").name)
        assertEquals("(no name)", account(userName = "  ").name)
        assertEquals("(no email)", account(userEmail = "").email)
        assertEquals("(no email)", account(userEmail = "  ").email)
    }

    @Test
    fun `whitespace around the name and email is trimmed`() {
        assertEquals("Jordan Smith", account(userName = " Jordan Smith\n").name)
        assertEquals("jordan@example.com", account(userEmail = " jordan@example.com ").email)
    }

    @Test
    fun `a missing avatar URL stays missing`() {
        assertNull(account(avatarUrl = null).avatarUrl)
    }

    @Test
    fun `a blank avatar URL counts as missing`() {
        assertNull(account(avatarUrl = "").avatarUrl)
        assertNull(account(avatarUrl = "  ").avatarUrl)
    }

    @Test
    fun `a protocol-relative avatar URL gets the https scheme`() {
        assertEquals("https://example.com/avatar.png", account(avatarUrl = "//example.com/avatar.png").avatarUrl)
        assertEquals("https://example.com/avatar.png", account(avatarUrl = " //example.com/avatar.png ").avatarUrl)
    }

    @Test
    fun `an avatar URL with a scheme is kept`() {
        assertEquals(
            "https://example.com//avatar.png",
            account(avatarUrl = "https://example.com//avatar.png").avatarUrl,
        )
    }

    @Test
    fun `highlights are offered only until granted`() {
        assertEquals(true, account(grantedPermissionValues = emptySet()).showsRequestHighlights)
        assertEquals(true, account(grantedPermissionValues = setOf("read_highlights")).showsRequestHighlights)
        assertEquals(false, account(grantedPermissionValues = setOf("profile", "highlights")).showsRequestHighlights)
    }

    @Test
    fun `only granted permissions are listed`() {
        assertEquals(emptyList(), grantedPermissionLabels(emptySet()))
        assertEquals(listOf("Email"), grantedPermissionLabels(setOf("email")))
    }

    @Test
    fun `a new grant joins the list`() {
        val grantedPermissionValues = setOf("email", "profile")

        assertEquals(listOf("Email", "Profile"), grantedPermissionLabels(grantedPermissionValues))
        assertEquals(
            listOf("Email", "Highlights", "Profile"),
            grantedPermissionLabels(grantedPermissionValues + "highlights"),
        )
    }

    @Test
    fun `openid is labeled with its proper capitalization`() {
        assertEquals(listOf("OpenID"), grantedPermissionLabels(setOf("openid")))
    }

    @Test
    fun `read and write permissions are listed separately`() {
        assertEquals(
            listOf("Read highlights", "Read notes", "Write highlights", "Write notes"),
            grantedPermissionLabels(setOf("write_notes", "read_notes", "write_highlights", "read_highlights")),
        )
        assertEquals(listOf("Read notes"), grantedPermissionLabels(setOf("read_notes")))
    }

    @Test
    fun `blank permissions are skipped`() {
        assertEquals(listOf("Email"), grantedPermissionLabels(setOf("", "  ", "email")))
    }

    @Test
    fun `permissions that differ only in whitespace are listed once`() {
        assertEquals(listOf("Email"), grantedPermissionLabels(setOf("email", " email ")))
    }

    @Test
    fun `permissions are sorted whatever order they were granted in`() {
        val labels = listOf("Email", "OpenID", "Profile")

        assertEquals(labels, grantedPermissionLabels(linkedSetOf("profile", "openid", "email")))
        assertEquals(labels, grantedPermissionLabels(linkedSetOf("openid", "email", "profile")))
    }

    @Test
    fun `a request that returned no result could not start`() {
        assertEquals("Highlights permission failed: the request couldn't start.", highlightsDataExchangeMessage(null))
    }

    @Test
    fun `a request that did not start says so`() {
        assertEquals(
            "Highlights permission failed: the request couldn't start.",
            message(DataExchangeStatus.NotStarted),
        )
    }

    @Test
    fun `granting highlights needs no message`() {
        assertNull(message(DataExchangeStatus.Granted, listOf("highlights")))
    }

    @Test
    fun `finishing without granting highlights says so`() {
        assertEquals("Highlights permission was not granted.", message(DataExchangeStatus.Granted))
        assertEquals("Highlights permission was not granted.", message(DataExchangeStatus.Granted, listOf("profile")))
    }

    @Test
    fun `backing out needs no message`() {
        assertNull(message(DataExchangeStatus.Cancelled))
    }

    @Test
    fun `a missing status says so`() {
        assertEquals(
            "Highlights permission failed: no status was returned.",
            message(DataExchangeStatus.Missing),
        )
    }

    @Test
    fun `an unknown status is quoted`() {
        assertEquals(
            "Highlights permission failed: unknown status \"expired\".",
            message(DataExchangeStatus.Unknown("expired")),
        )
    }
}
