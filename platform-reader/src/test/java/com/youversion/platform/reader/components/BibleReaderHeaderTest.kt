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
import androidx.compose.ui.unit.dp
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
    private var layout by mutableStateOf(topToolbarLayout(isCompact = true, showsPlayButton = false))

    private fun topToolbarLayout(
        isCompact: Boolean,
        showsPlayButton: Boolean,
    ) = ReaderToolbarLayout(
        availableWidth = if (isCompact) 599.dp else 600.dp,
        hasBottomToolbar = false,
        showsPlayButton = showsPlayButton,
    )

    private fun renderHeaderWithAudio(
        isCompact: Boolean,
        initialState: PlayButtonState,
        onSearchClick: () -> Unit = {},
    ) {
        showAudio(isCompact, initialState)
        renderHeader(
            onSearchClick = onSearchClick,
            audioToolbarButton = { ReaderAudioToolbarButton(playButtonState = playButtonState, onClick = {}) },
        )
    }

    private fun showAudio(
        isCompact: Boolean,
        state: PlayButtonState,
    ) {
        playButtonState = state
        layout = topToolbarLayout(isCompact, showsPlayButton = state != PlayButtonState.Hidden)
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
                    showsSearchInToolbar = layout.showsSearchInTopToolbar,
                    showsSearchInOverflow = layout.showsSearchInOverflow,
                    audioToolbarButton = audioToolbarButton,
                    showsAudioToolbarButton = layout.showsPlayInTopToolbar,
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
    fun `in a compact header Play takes the place of Search, which opens from the overflow menu`() {
        var searchCount = 0
        renderHeaderWithAudio(
            isCompact = true,
            initialState = PlayButtonState.Hidden,
            onSearchClick = { searchCount++ },
        )
        val searchPlace = bounds("Search")

        showAudio(isCompact = true, state = PlayButtonState.Enabled)

        composeTestRule.onNodeWithContentDescription("Search").assertDoesNotExist()
        assertEquals(searchPlace, bounds("Play"))
        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Search").performClick()
        assertEquals(1, searchCount)
    }

    @Test
    fun `in a compact header Search returns to the toolbar and leaves the overflow menu when Play hides`() {
        renderHeaderWithAudio(isCompact = true, initialState = PlayButtonState.Enabled)
        val playPlace = bounds("Play")

        showAudio(isCompact = true, state = PlayButtonState.Hidden)

        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
        assertEquals(playPlace, bounds("Search"))
        composeTestRule.onNodeWithContentDescription("More").performClick()
        composeTestRule.onNodeWithText("Fonts & Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search").assertDoesNotExist()
    }

    @Test
    fun `in a wide header Play comes and goes beside Search without moving it or the version`() {
        renderHeaderWithAudio(isCompact = false, initialState = PlayButtonState.Hidden)
        val searchPlace = bounds("Search")
        val versionPlace = bounds("Language")
        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()

        PlayButtonState.entries.reversed().forEach { state ->
            showAudio(isCompact = false, state = state)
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
        renderHeaderWithAudio(isCompact = true, initialState = PlayButtonState.Enabled)
        val playPlace = bounds("Play")

        showAudio(isCompact = true, state = PlayButtonState.Disabled)

        composeTestRule.onNodeWithContentDescription("Play").assertIsNotEnabled()
        assertEquals(playPlace, bounds("Play"))
        composeTestRule.onNodeWithContentDescription("Search").assertDoesNotExist()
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
        renderHeaderWithAudio(isCompact = false, initialState = PlayButtonState.Enabled)
        composeTestRule.mainClock.autoAdvance = false

        showAudio(isCompact = false, state = PlayButtonState.Hidden)
        repeat(3) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }

        composeTestRule
            .onAllNodesWithContentDescription("Play")
            .assertCountEquals(if (isStillFading) 1 else 0)
    }
}
