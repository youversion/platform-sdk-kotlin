package com.youversion.platform.ui.signin

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SignOutConfirmationAlertTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `dialog is displayed`() {
        composeTestRule.setContent {
            SignOutConfirmationAlert(onDismissRequest = {}, onConfirm = {})
        }
        composeTestRule.onNodeWithText("Are you sure you want to sign out from YouVersion?").assertIsDisplayed()
        composeTestRule.onNodeWithText("You'll need to sign in again to access your highlights.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign out").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test
    fun `confirm button invokes onConfirm`() {
        var onConfirmCalled = false
        composeTestRule.setContent {
            SignOutConfirmationAlert(onDismissRequest = {}, onConfirm = { onConfirmCalled = true })
        }
        composeTestRule.onNodeWithText("Sign out").performClick()
        assertTrue(onConfirmCalled)
    }

    @Test
    fun `cancel button invokes onDismissRequest`() {
        var onDismissRequestCalled = false
        composeTestRule.setContent {
            SignOutConfirmationAlert(
                onDismissRequest = { onDismissRequestCalled = true },
                onConfirm = {},
            )
        }
        composeTestRule.onNodeWithText("Cancel").performClick()
        assertTrue(onDismissRequestCalled)
    }
}
