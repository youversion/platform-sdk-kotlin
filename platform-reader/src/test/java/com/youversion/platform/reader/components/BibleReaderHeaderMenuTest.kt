package com.youversion.platform.reader.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BibleReaderHeaderMenuTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `renders the BibleReaderHeaderMenu when dropdown menu is clicked`() {
        composeTestRule.setContent {
            BibleReaderHeaderDropdownMenu(
                isSignInProcessing = false,
                signedIn = false,
                onOpenMenu = {},
                onFontSettingsClick = {},
                onSignInClick = {},
                onSignOutClick = {},
            )
        }

        composeTestRule.onNodeWithText("Fonts & Settings").assertIsNotDisplayed()
        composeTestRule.onNodeWithText("Sign in").assertIsNotDisplayed()

        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Fonts & Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test
    fun `Search shows only when asked for, and closes the menu when chosen`() {
        var showsSearch by mutableStateOf(false)
        var searchCount = 0
        composeTestRule.setContent {
            BibleReaderHeaderDropdownMenu(
                isSignInProcessing = false,
                signedIn = false,
                onOpenMenu = {},
                onFontSettingsClick = {},
                onSignInClick = {},
                onSignOutClick = {},
                showsSearch = showsSearch,
                onSearchClick = { searchCount++ },
            )
        }
        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Fonts & Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search").assertDoesNotExist()

        showsSearch = true
        composeTestRule.onNodeWithText("Search").performClick()

        assertEquals(1, searchCount)
        composeTestRule.onNodeWithText("Fonts & Settings").assertDoesNotExist()
    }

    @Test
    fun `Font settings triggers the onFontSettingsClick`() {
        var fontSettingsClicked = false
        composeTestRule.setContent {
            BibleReaderHeaderDropdownMenu(
                isSignInProcessing = false,
                signedIn = false,
                onOpenMenu = {},
                onFontSettingsClick = { fontSettingsClicked = true },
                onSignInClick = {},
                onSignOutClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Fonts & Settings").performClick()
        assertTrue(fontSettingsClicked)

        composeTestRule.onNodeWithText("Sign in").assertIsNotDisplayed()
        composeTestRule.onNodeWithText("Fonts & Settings").assertIsNotDisplayed()
    }

    @Test
    fun `Sign In triggers the onSignInClick`() {
        val signInClicked = mutableStateOf(false)
        composeTestRule.setContent {
            BibleReaderHeaderDropdownMenu(
                isSignInProcessing = false,
                signedIn = signInClicked.value,
                onOpenMenu = {},
                onFontSettingsClick = {},
                onSignInClick = { signInClicked.value = true },
                onSignOutClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Sign in").performClick()
        assertTrue(signInClicked.value)

        composeTestRule.onNodeWithText("Fonts & Settings").assertIsNotDisplayed()
        composeTestRule.onNodeWithContentDescription("More").performClick()

        composeTestRule.onNodeWithText("Fonts & Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign out").assertIsDisplayed()
    }

    @Test
    fun `Sign Out triggers the onSignOutClick`() {
        val signOutClicked = mutableStateOf(false)
        composeTestRule.setContent {
            BibleReaderHeaderDropdownMenu(
                isSignInProcessing = false,
                signedIn = !signOutClicked.value,
                onOpenMenu = {},
                onFontSettingsClick = {},
                onSignInClick = {},
                onSignOutClick = { signOutClicked.value = true },
            )
        }

        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Sign out").performClick()
        assertTrue(signOutClicked.value)

        composeTestRule.onNodeWithText("Fonts & Settings").assertIsNotDisplayed()
        composeTestRule.onNodeWithContentDescription("More").performClick()

        composeTestRule.onNodeWithText("Fonts & Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test
    fun `Sign In and Sign Out menu items disabled when isSignInProcessing is true`() {
        val isSignedIn = mutableStateOf(false)
        val loading = mutableStateOf(true)
        composeTestRule.setContent {
            BibleReaderHeaderDropdownMenu(
                isSignInProcessing = loading.value,
                signedIn = isSignedIn.value,
                onOpenMenu = {},
                onFontSettingsClick = {},
                onSignInClick = { isSignedIn.value = true },
                onSignOutClick = { isSignedIn.value = false },
            )
        }

        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Sign in").assertIsNotEnabled()
        loading.value = false

        composeTestRule.onNodeWithText("Sign in").performClick()
        loading.value = true

        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Sign out").assertIsNotEnabled()
        loading.value = false
        composeTestRule.onNodeWithText("Sign out").assertIsEnabled()
    }
}
