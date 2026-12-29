package com.youversion.platform.reader.components

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReducedMotionTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `turning Reduce Motion on while composed updates without recreating the reader`() {
        composeTestRule.setContent {
            Text(if (rememberIsReducedMotion()) "reduced" else "animated")
        }
        composeTestRule.onNodeWithText("animated").assertExists()

        turnOnReducedMotion()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("reduced").assertExists()
    }
}
