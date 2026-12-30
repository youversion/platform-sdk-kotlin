package com.youversion.platform.reader.components

import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals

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

    @Test
    fun `a scale that is not a number leaves animations on`() {
        Settings.Global.putString(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            "unreadable",
        )

        composeTestRule.setContent {
            Text(if (rememberIsReducedMotion()) "reduced" else "animated")
        }

        composeTestRule.onNodeWithText("animated").assertExists()
    }

    @Test
    fun `the setting is observed only while composed`() {
        val resolver = shadowOf(RuntimeEnvironment.getApplication().contentResolver)
        val scaleUri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        var isShown by mutableStateOf(false)
        composeTestRule.setContent {
            if (isShown) Text(if (rememberIsReducedMotion()) "reduced" else "animated")
        }
        composeTestRule.waitForIdle()
        val observerCountBefore = resolver.getContentObservers(scaleUri).size

        isShown = true
        composeTestRule.waitForIdle()
        assertEquals(observerCountBefore + 1, resolver.getContentObservers(scaleUri).size)

        isShown = false
        composeTestRule.waitForIdle()
        assertEquals(observerCountBefore, resolver.getContentObservers(scaleUri).size)
    }
}
