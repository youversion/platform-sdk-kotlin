package com.youversion.platform.ui.views.versions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class BibleVersionPickingButtonTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val mockVersionRepository = mockk<BibleVersionRepository>(relaxed = true)
    private val mockLanguageRepository = mockk<LanguageRepository>(relaxed = true)

    private val testBibleVersion =
        BibleVersion(
            id = 1,
            abbreviation = "KJV",
            localizedAbbreviation = "KJV",
        )
    private val niv =
        BibleVersion(
            id = 2,
            abbreviation = "NIV",
            localizedAbbreviation = "NIV",
        )

    @Before
    fun setUp() {
        coEvery { mockVersionRepository.version(any()) } returns testBibleVersion

        PlatformKoinGraph.start(
            listOf(
                module {
                    single { mockVersionRepository }
                    single { mockLanguageRepository }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
    }

    @Test
    fun `displays abbreviation after async version load`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(initialVersionId = 1)
            }
        }

        composeTestRule.waitUntil(
            conditionDescription = "Abbreviation appears after async version load",
        ) {
            composeTestRule.onAllNodesWithText("KJV").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("KJV").assertIsDisplayed()
    }

    @Test
    fun `a later initial version replaces the abbreviation`() {
        coEvery { mockVersionRepository.version(1) } returns testBibleVersion
        coEvery { mockVersionRepository.version(2) } returns niv
        var versionId by mutableStateOf(1)

        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(initialVersionId = versionId)
            }
        }
        composeTestRule.waitUntil(conditionDescription = "The first version's abbreviation appears") {
            composeTestRule.onAllNodesWithText("KJV").fetchSemanticsNodes().isNotEmpty()
        }

        versionId = 2

        composeTestRule.waitUntil(conditionDescription = "The host's new version replaces the abbreviation") {
            composeTestRule.onAllNodesWithText("NIV").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("NIV").assertIsDisplayed()
    }

    @Test
    fun `a host version change does not call onVersionChange`() {
        coEvery { mockVersionRepository.version(1) } returns testBibleVersion
        coEvery { mockVersionRepository.version(2) } returns niv
        var versionId by mutableStateOf(1)
        val receivedVersionIds = mutableListOf<Int>()
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(
                    initialVersionId = versionId,
                    onVersionChange = { receivedVersionIds += it.id },
                )
            }
        }
        composeTestRule.waitUntil(conditionDescription = "The first version is reported") {
            receivedVersionIds.isNotEmpty()
        }

        versionId = 2
        composeTestRule.waitUntil(conditionDescription = "The host's new version replaces the abbreviation") {
            composeTestRule.onAllNodesWithText("NIV").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf(1), receivedVersionIds)
    }

    @Test
    fun `a slow load of the previous initial version does not replace the later one`() {
        val firstVersionLoad = CompletableDeferred<Unit>()
        coEvery { mockVersionRepository.version(1) } coAnswers {
            firstVersionLoad.await()
            testBibleVersion
        }
        coEvery { mockVersionRepository.version(2) } returns niv
        var versionId by mutableStateOf(1)
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(initialVersionId = versionId)
            }
        }
        composeTestRule.waitForIdle()

        versionId = 2
        composeTestRule.waitUntil(conditionDescription = "The host's new version shows") {
            composeTestRule.onAllNodesWithText("NIV").fetchSemanticsNodes().isNotEmpty()
        }
        firstVersionLoad.complete(Unit)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("NIV").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithText("KJV").fetchSemanticsNodes().size)
    }

    @Test
    fun `invokes onVersionChange callback when version loads`() {
        var receivedVersion: BibleVersion? = null

        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(
                    initialVersionId = 1,
                    onVersionChange = { receivedVersion = it },
                )
            }
        }

        composeTestRule.waitUntil(
            conditionDescription = "onVersionChange fires after async load",
        ) {
            receivedVersion != null
        }

        assertEquals(testBibleVersion, receivedVersion)
    }

    @Test
    fun `tapping button opens the version picker sheet`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(initialVersionId = 1)
            }
        }

        composeTestRule.waitUntil(
            conditionDescription = "Button renders the abbreviation",
        ) {
            composeTestRule.onAllNodesWithText("KJV").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("KJV").performClick()

        composeTestRule.onNodeWithText("Bible Versions").assertIsDisplayed()
    }

    @Test
    fun `selecting a version in the sheet fires onVersionChange with the selected version`() {
        val newVersion =
            BibleVersion(
                id = 2,
                abbreviation = "NIV",
                localizedAbbreviation = "NIV",
                title = "New International Version",
                languageTag = "en",
            )
        coEvery { mockVersionRepository.fullVersions("en") } returns listOf(newVersion)
        coEvery { mockVersionRepository.permittedVersionsListing() } returns listOf(newVersion)

        val receivedVersions = mutableListOf<BibleVersion>()

        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(
                    initialVersionId = 1,
                    onVersionChange = { receivedVersions.add(it) },
                )
            }
        }

        composeTestRule.waitUntil(
            conditionDescription = "Initial version load fires onVersionChange",
        ) {
            receivedVersions.isNotEmpty()
        }

        composeTestRule.onNodeWithText("KJV").performClick()

        composeTestRule.waitUntil(
            conditionDescription = "Version row visible inside sheet",
        ) {
            composeTestRule.onAllNodesWithText("New International Version").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("New International Version").performClick()

        composeTestRule.waitUntil(
            conditionDescription = "Selected version delivered to onVersionChange",
        ) {
            receivedVersions.lastOrNull() == newVersion
        }
    }

    @Test
    fun `a version picked in the sheet stays when the host passes it back`() {
        val listedVersion =
            BibleVersion(
                id = 2,
                abbreviation = "NIV",
                localizedAbbreviation = "NIV",
                title = "New International Version",
                languageTag = "en",
            )
        coEvery { mockVersionRepository.fullVersions("en") } returns listOf(listedVersion)
        coEvery { mockVersionRepository.permittedVersionsListing() } returns listOf(listedVersion)
        coEvery { mockVersionRepository.version(2) } throws IllegalStateException("offline")
        every { mockVersionRepository.downloadedVersions } returns listOf(1)
        val receivedVersionIds = mutableListOf<Int>()
        var versionId by mutableStateOf(1)
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(
                    initialVersionId = versionId,
                    onVersionChange = {
                        receivedVersionIds += it.id
                        versionId = it.id
                    },
                )
            }
        }
        composeTestRule.waitUntil(conditionDescription = "The first version loads") {
            receivedVersionIds.isNotEmpty()
        }

        composeTestRule.onNodeWithText("KJV").performClick()
        composeTestRule.waitUntil(conditionDescription = "Version row visible inside sheet") {
            composeTestRule.onAllNodesWithText("New International Version").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("New International Version").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf(1, 2), receivedVersionIds)
    }

    @Test
    fun `a pick keeps the chosen version when an older load finishes`() {
        val hostVersionLoad = CompletableDeferred<Unit>()
        val esv =
            BibleVersion(
                id = 3,
                abbreviation = "ESV",
                localizedAbbreviation = "ESV",
                title = "English Standard Version",
                languageTag = "en",
            )
        coEvery { mockVersionRepository.version(2) } coAnswers {
            hostVersionLoad.await()
            niv
        }
        coEvery { mockVersionRepository.fullVersions("en") } returns listOf(esv)
        coEvery { mockVersionRepository.permittedVersionsListing() } returns listOf(esv)
        val receivedVersionIds = mutableListOf<Int>()
        var versionId by mutableStateOf(1)
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(
                    initialVersionId = versionId,
                    onVersionChange = {
                        receivedVersionIds += it.id
                        versionId = it.id
                    },
                )
            }
        }
        composeTestRule.waitUntil(conditionDescription = "The first version loads") {
            receivedVersionIds.isNotEmpty()
        }
        composeTestRule.onNodeWithText("KJV").performClick()
        composeTestRule.waitUntil(conditionDescription = "Version row visible inside sheet") {
            composeTestRule.onAllNodesWithText("English Standard Version").fetchSemanticsNodes().isNotEmpty()
        }

        versionId = 2
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("English Standard Version").performClick()
        composeTestRule.waitForIdle()
        hostVersionLoad.complete(Unit)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("ESV").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithText("NIV").fetchSemanticsNodes().size)
        assertEquals(3, receivedVersionIds.last())
    }

    @Test
    fun `tapping Languages in the sheet navigates to the languages screen`() {
        val testVersion =
            BibleVersion(
                id = 2,
                abbreviation = "NIV",
                localizedAbbreviation = "NIV",
                title = "New International Version",
                languageTag = "en",
            )
        val spanishVersion =
            BibleVersion(
                id = 3,
                abbreviation = "RV",
                localizedAbbreviation = "RV",
                title = "Reina-Valera",
                languageTag = "es",
            )
        coEvery { mockVersionRepository.fullVersions("en") } returns listOf(testVersion)
        coEvery { mockVersionRepository.permittedVersionsListing() } returns listOf(testVersion, spanishVersion)

        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(initialVersionId = 1)
            }
        }

        composeTestRule.waitUntil(
            conditionDescription = "Initial version loaded",
        ) {
            composeTestRule.onAllNodesWithText("KJV").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("KJV").performClick()

        composeTestRule.waitUntil(
            conditionDescription = "Versions screen finished loading",
        ) {
            composeTestRule.onAllNodesWithText("New International Version").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("Language").performClick()

        composeTestRule.onNodeWithText("Suggested").assertIsDisplayed()
    }

    @Test
    fun `selecting a language returns to versions screen with versions for that language`() {
        val englishVersion =
            BibleVersion(
                id = 2,
                abbreviation = "NIV",
                localizedAbbreviation = "NIV",
                title = "New International Version",
                languageTag = "en",
            )
        val spanishVersion =
            BibleVersion(
                id = 3,
                abbreviation = "RV",
                localizedAbbreviation = "RV",
                title = "Reina-Valera",
                languageTag = "es",
            )

        coEvery { mockVersionRepository.fullVersions("en") } returns listOf(englishVersion)
        coEvery { mockVersionRepository.fullVersions("es") } returns listOf(spanishVersion)
        coEvery { mockVersionRepository.permittedVersionsListing() } returns listOf(englishVersion, spanishVersion)

        coEvery { mockLanguageRepository.allPermittedLanguageTags() } returns listOf("en", "es")
        coEvery { mockLanguageRepository.suggestedLanguageTags() } returns listOf("es")
        every { mockLanguageRepository.languageName("es") } returns "Spanish"
        every { mockLanguageRepository.languageName("en") } returns "English"

        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleVersionPickingButton(initialVersionId = 1)
            }
        }

        composeTestRule.waitUntil(conditionDescription = "Initial version loaded") {
            composeTestRule.onAllNodesWithText("KJV").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("KJV").performClick()

        composeTestRule.waitUntil(conditionDescription = "Versions screen loaded") {
            composeTestRule.onAllNodesWithText("New International Version").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Language").performClick()

        composeTestRule.waitUntil(conditionDescription = "Languages screen rendered with rows") {
            composeTestRule.onAllNodesWithText("Spanish").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Spanish").performClick()

        composeTestRule.waitUntil(conditionDescription = "Returned to versions screen with Spanish versions") {
            composeTestRule.onAllNodesWithText("Reina-Valera").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
