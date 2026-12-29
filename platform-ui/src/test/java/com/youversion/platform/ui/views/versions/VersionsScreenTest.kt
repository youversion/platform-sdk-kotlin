package com.youversion.platform.ui.views.versions

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.ui.R
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class VersionsScreenTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val stateFlow = MutableStateFlow(BibleVersionsViewModel.State())

    private val mockViewModel =
        mockk<BibleVersionsViewModel>(relaxed = true) {
            every { state } returns stateFlow
        }

    private fun stateWithVersionLanguages(vararg languageTags: String) =
        BibleVersionsViewModel.State(
            initializing = false,
            permittedMinimalVersions =
                languageTags.mapIndexed { index, languageTag -> BibleVersion(id = index, languageTag = languageTag) },
        )

    private fun renderScreen(
        onBackClick: () -> Unit = {},
        onLanguagesClick: () -> Unit = {},
        onVersionSelect: (BibleVersion) -> Unit = {},
    ) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                VersionsScreen(
                    viewModel = mockViewModel,
                    onBackClick = onBackClick,
                    onLanguagesClick = onLanguagesClick,
                    onVersionSelect = onVersionSelect,
                )
            }
        }
    }

    // ----- Top App Bar

    @Test
    fun `displays Versions title in top app bar`() {
        renderScreen()

        composeTestRule.onNodeWithText("Bible Versions").assertIsDisplayed()
    }

    @Test
    fun `shows version count and language count subtitle when versionsCount is greater than zero`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions =
                    listOf(
                        BibleVersion(id = 1, languageTag = "en"),
                        BibleVersion(id = 2, languageTag = "es"),
                        BibleVersion(id = 3, languageTag = "en"),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("3 Versions in 2 Languages").assertIsDisplayed()
    }

    @Test
    fun `subtitle is singular for one version in one language`() {
        stateFlow.value = stateWithVersionLanguages("en")

        renderScreen()

        composeTestRule.onNodeWithText("1 Version in 1 Language").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "es-rES")
    fun `subtitle is in the language of a shipped locale`() {
        stateFlow.value = stateWithVersionLanguages("en", "es", "en")

        renderScreen()

        val resources = composeTestRule.activity.resources
        val spanishStatistics = resources.getString(R.string.yv_versions_statistics, "3", "2")
        val spanishVersions = resources.getQuantityString(R.plurals.yv_versions_count, 3, "3")
        val spanishLanguages = resources.getQuantityString(R.plurals.yv_languages_count, 2, "2")
        val spanishPlurals = resources.getString(R.string.yv_versions_in_languages, spanishVersions, spanishLanguages)
        val hasSpanishPlurals =
            spanishVersions != "3 Versions" &&
                spanishLanguages != "2 Languages" &&
                spanishPlurals != "$spanishVersions in $spanishLanguages"
        val expected = if (hasSpanishPlurals) spanishPlurals else spanishStatistics

        assertNotEquals("3 Versions in 2 Languages", expected)
        composeTestRule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun `does not show subtitle when versionsCount is zero`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = emptyList(),
            )

        renderScreen()

        composeTestRule.onNodeWithText("Versions in", substring = true).assertDoesNotExist()
    }

    // ----- LanguageSelector

    @Test
    fun `displays Language label and active language name in language selector`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                activeLanguageName = "Español",
            )

        renderScreen()

        composeTestRule.onNodeWithText("Language").assertIsDisplayed()
        composeTestRule.onNodeWithText("Español").assertIsDisplayed()
    }

    @Test
    fun `language selector is disabled during initialization`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = true,
            )
        var isLanguagesClicked = false

        renderScreen(onLanguagesClick = { isLanguagesClicked = true })

        composeTestRule.onNodeWithText("Language").performClick()
        composeTestRule.waitForIdle()
        assertFalse(isLanguagesClicked)
    }

    @Test
    fun `language selector calls onLanguagesClick when enabled`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions =
                    listOf(
                        BibleVersion(id = 1, languageTag = "en"),
                        BibleVersion(id = 2, languageTag = "es"),
                    ),
            )
        var isLanguagesClicked = false

        renderScreen(onLanguagesClick = { isLanguagesClicked = true })

        composeTestRule.onNodeWithText("Language").performClick()
        composeTestRule.waitForIdle()
        assertTrue(isLanguagesClicked)
    }

    @Test
    fun `hides language selector when only one language is permitted`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
            )

        renderScreen()

        composeTestRule.onNodeWithText("Language").assertDoesNotExist()
    }

    @Test
    fun `shows language selector when multiple languages are permitted`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions =
                    listOf(
                        BibleVersion(id = 1, languageTag = "en"),
                        BibleVersion(id = 2, languageTag = "es"),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("Language").assertIsDisplayed()
    }

    // ----- Section Header

    @Test
    fun `shows section header with active language name and version count`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                activeLanguageName = "English",
                activeLanguageTag = "en",
                permittedMinimalVersions =
                    listOf(
                        BibleVersion(id = 1, languageTag = "en"),
                        BibleVersion(id = 2, languageTag = "en"),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("English Versions (2)").assertIsDisplayed()
    }

    // ----- Loading State

    @Test
    fun `shows CircularProgressIndicator when initializing`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = true,
            )

        renderScreen()

        composeTestRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("No versions found").assertDoesNotExist()
    }

    // ----- Empty State

    @Test
    fun `shows empty state message when showEmptyState is true`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = emptyList(),
            )

        renderScreen()

        composeTestRule.onNodeWithText("No versions found").assertIsDisplayed()
    }

    // ----- Version List

    @Test
    fun `renders version rows when versions are available`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 1,
                            localizedAbbreviation = "KJV",
                            localizedTitle = "King James Version",
                            languageTag = "en",
                        ),
                        BibleVersion(
                            id = 2,
                            localizedAbbreviation = "NIV",
                            localizedTitle = "New International Version",
                            languageTag = "en",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("KJV").assertIsDisplayed()
        composeTestRule.onNodeWithText("King James Version").assertIsDisplayed()
        composeTestRule.onNodeWithText("NIV").assertIsDisplayed()
        composeTestRule.onNodeWithText("New International Version").assertIsDisplayed()
    }

    @Test
    fun `clicking version row calls onVersionSelect with correct version`() {
        val kjv =
            BibleVersion(
                id = 1,
                localizedAbbreviation = "KJV",
                localizedTitle = "King James Version",
                languageTag = "en",
            )
        val niv =
            BibleVersion(
                id = 2,
                localizedAbbreviation = "NIV",
                localizedTitle = "New International Version",
                languageTag = "en",
            )
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions =
                    listOf(
                        BibleVersion(id = 1, languageTag = "en"),
                        BibleVersion(id = 2, languageTag = "en"),
                    ),
                activeLanguageVersions = listOf(kjv, niv),
            )
        var selectedVersion: BibleVersion? = null

        renderScreen(onVersionSelect = { selectedVersion = it })

        composeTestRule.onNodeWithText("King James Version").performClick()
        composeTestRule.waitForIdle()
        assertEquals(kjv, selectedVersion)

        composeTestRule.onNodeWithText("New International Version").performClick()
        composeTestRule.waitForIdle()
        assertEquals(niv, selectedVersion)
    }

    @Test
    fun `clicking info icon dispatches VersionInfoTapped action`() {
        val version =
            BibleVersion(
                id = 1,
                localizedAbbreviation = "KJV",
                localizedTitle = "King James Version",
                languageTag = "en",
            )
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                activeLanguageVersions = listOf(version),
            )

        renderScreen()

        composeTestRule.onNodeWithContentDescription("Bible Version Details").performClick()
        composeTestRule.waitForIdle()

        verify {
            mockViewModel.onAction(BibleVersionsViewModel.Action.VersionInfoTapped(version))
        }
    }

    // ----- BibleVersionRow Display

    @Test
    fun `displays localizedAbbreviation when available`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 1,
                            localizedAbbreviation = "RVR",
                            abbreviation = "RV1960",
                            languageTag = "es",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("RVR").assertIsDisplayed()
    }

    @Test
    fun `displays abbreviation when localizedAbbreviation is null`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 1,
                            localizedAbbreviation = null,
                            abbreviation = "RV1960",
                            languageTag = "es",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("RV1960").assertIsDisplayed()
    }

    @Test
    fun `displays id as abbreviation when both localizedAbbreviation and abbreviation are null`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 42, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 42,
                            localizedAbbreviation = null,
                            abbreviation = null,
                            title = "Forty Two",
                            languageTag = "en",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("42").assertIsDisplayed()
    }

    @Test
    fun `displays localizedTitle when available`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 1,
                            localizedTitle = "Reina Valera",
                            title = "Reina-Valera 1960",
                            languageTag = "es",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("Reina Valera").assertIsDisplayed()
    }

    @Test
    fun `displays title when localizedTitle is null`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 1,
                            localizedTitle = null,
                            title = "Reina-Valera 1960",
                            languageTag = "es",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("Reina-Valera 1960").assertIsDisplayed()
    }

    @Test
    fun `displays id as title when both localizedTitle and title are null`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 77, languageTag = "en")),
                activeLanguageVersions =
                    listOf(
                        BibleVersion(
                            id = 77,
                            localizedTitle = null,
                            title = null,
                            localizedAbbreviation = "TEST",
                            languageTag = "en",
                        ),
                    ),
            )

        renderScreen()

        composeTestRule.onNodeWithText("77").assertIsDisplayed()
    }

    // ----- Bottom Sheet

    @Test
    fun `does not show VersionInfoBottomSheet when selectedBibleVersion is null`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                selectedBibleVersion = null,
            )

        renderScreen()

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("King James Version").assertDoesNotExist()
    }

    @Test
    fun `shows VersionInfoBottomSheet when selectedBibleVersion is non-null`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                selectedBibleVersion = BibleVersion.preview,
            )

        renderScreen()

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("King James Version").assertIsDisplayed()
    }

    @Ignore("TODO: Re-enable when offline downloads UI is uncommented in VersionInfoBottomSheet")
    @Test
    fun `dismissing bottom sheet via Maybe Later dispatches VersionDismissed action`() {
        stateFlow.value =
            BibleVersionsViewModel.State(
                initializing = false,
                permittedMinimalVersions = listOf(BibleVersion(id = 1, languageTag = "en")),
                selectedBibleVersion = BibleVersion.preview,
            )

        renderScreen()

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Maybe Later").performClick()
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(BibleVersionsViewModel.Action.VersionDismissed) }
    }

    // ----- Search Bar

    @Test
    fun `search toggle icon is shown by default`() {
        renderScreen()

        composeTestRule.onNodeWithContentDescription("Search versions").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close the search input").assertDoesNotExist()
    }

    @Test
    fun `search bar is hidden by default`() {
        renderScreen()

        composeTestRule.onNodeWithText("Search").assertDoesNotExist()
    }

    @Test
    fun `clicking search toggle icon shows search bar and swaps icon to close`() {
        renderScreen()

        composeTestRule.onNodeWithContentDescription("Search versions").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Search").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close the search input").assertIsDisplayed()
    }

    @Test
    fun `clicking close icon hides search bar and clears non-empty search query`() {
        stateFlow.value = BibleVersionsViewModel.State(versionSearchQuery = "john")

        renderScreen()
        composeTestRule.onNodeWithContentDescription("Search versions").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("john").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Close the search input").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("Search versions").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close the search input").assertDoesNotExist()
        verify { mockViewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged("")) }
    }

    @Test
    fun `typing in search bar sends VersionSearchQueryChanged`() {
        renderScreen()

        composeTestRule.onNodeWithContentDescription("Search versions").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasSetTextAction()).performTextInput("k")
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged("k")) }
    }

    @Test
    fun `search bar reflects current versionSearchQuery from state`() {
        stateFlow.value = BibleVersionsViewModel.State(versionSearchQuery = "john")

        renderScreen()
        composeTestRule.onNodeWithContentDescription("Search versions").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("john").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search").assertDoesNotExist()
    }

    @Test
    fun `clicking back arrow clears version search query and invokes onBackClick`() {
        stateFlow.value = BibleVersionsViewModel.State(versionSearchQuery = "john")
        var backInvoked = false

        renderScreen(onBackClick = { backInvoked = true })

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged("")) }
        assertEquals(true, backInvoked)
    }

    @Test
    fun `system back exits search mode and clears query when search is visible`() {
        renderScreen()
        composeTestRule.onNodeWithContentDescription("Search versions").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Close the search input").assertIsDisplayed()

        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("Search versions").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close the search input").assertDoesNotExist()
        verify { mockViewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged("")) }
    }
}
