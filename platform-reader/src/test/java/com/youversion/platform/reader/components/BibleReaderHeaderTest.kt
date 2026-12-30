package com.youversion.platform.reader.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.youversion.platform.reader.audio.PlayButtonState
import com.youversion.platform.reader.audio.ReaderAudioToolbarButton
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
class BibleReaderHeaderTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var playButtonState by mutableStateOf(PlayButtonState.Hidden)

    private fun renderHeaderWithAudio(initialState: PlayButtonState) {
        playButtonState = initialState
        renderHeader(
            audioToolbarButton = { ReaderAudioToolbarButton(playButtonState = playButtonState, onClick = {}) },
        )
    }

    private fun bounds(label: String) = composeTestRule.onNodeWithContentDescription(label).getUnclippedBoundsInRoot()

    /** Renders the header, defaulting everything a given test does not care about. */
    private fun renderHeader(
        onVersionClick: () -> Unit = {},
        onSearchClick: () -> Unit = {},
        audioToolbarButton: (@Composable () -> Unit)? = null,
    ) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleReaderHeader(
                    isSignInProcessing = false,
                    signedIn = true,
                    scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState()),
                    versionAbbreviation = "NIV",
                    onVersionClick = onVersionClick,
                    onSearchClick = onSearchClick,
                    onOpenHeaderMenu = {},
                    onFontSettingsClick = {},
                    onSignInClick = {},
                    onSignOutClick = {},
                    audioToolbarButton = audioToolbarButton,
                    showsAudioToolbarButton = playButtonState != PlayButtonState.Hidden,
                )
            }
        }
    }

    @Test
    fun `renders header with version abbreviation`() {
        renderHeader()

        composeTestRule.onNodeWithContentDescription("More").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Language").assertIsDisplayed()
        composeTestRule.onNodeWithText("NIV").assertIsDisplayed()
    }

    @Test
    fun `clicking version button triggers onVersionClick`() {
        var onVersionClicked = false
        renderHeader(onVersionClick = { onVersionClicked = true })

        composeTestRule.onNodeWithText("NIV").performClick()

        assertTrue(onVersionClicked)
    }

    @Test
    fun `renders a labelled search button`() {
        renderHeader()

        composeTestRule.onNodeWithContentDescription("Search").assertIsDisplayed()
    }

    @Test
    fun `clicking search button triggers onSearchClick`() {
        var onSearchClicked = false
        renderHeader(onSearchClick = { onSearchClicked = true })

        composeTestRule.onNodeWithContentDescription("Search").performClick()

        assertTrue(onSearchClicked)
    }

    @Test
    fun `Play comes and goes beside Search without moving it or the version`() {
        renderHeaderWithAudio(initialState = PlayButtonState.Hidden)
        val searchPlace = bounds("Search")
        val versionPlace = bounds("Language")
        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()

        PlayButtonState.entries.reversed().forEach { state ->
            playButtonState = state
            composeTestRule.waitForIdle()

            assertEquals(searchPlace, bounds("Search"), "$state")
            assertEquals(versionPlace, bounds("Language"), "$state")
            if (state == PlayButtonState.Hidden) {
                composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
            } else {
                assertTrue(bounds("Play").right <= searchPlace.left)
            }
        }
    }

    @Test
    fun `while a lookup is pending Play stays where it was`() {
        renderHeaderWithAudio(initialState = PlayButtonState.Enabled)
        val playPlace = bounds("Play")

        playButtonState = PlayButtonState.Disabled

        composeTestRule.onNodeWithContentDescription("Play").assertIsNotEnabled()
        assertEquals(playPlace, bounds("Play"))
    }

    @Test
    fun `Play fades out`() {
        assertPlayAfterThreeFrames(isStillFading = true)
    }

    @Test
    fun `with Reduce Motion on Play hides at once`() {
        turnOnReducedMotion()
        assertPlayAfterThreeFrames(isStillFading = false)
    }

    private fun assertPlayAfterThreeFrames(isStillFading: Boolean) {
        renderHeaderWithAudio(initialState = PlayButtonState.Enabled)
        composeTestRule.mainClock.autoAdvance = false

        playButtonState = PlayButtonState.Hidden
        repeat(3) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }

        composeTestRule
            .onAllNodesWithContentDescription("Play")
            .assertCountEquals(if (isStillFading) 1 else 0)
    }
}
