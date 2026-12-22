package com.youversion.platform.ui.views.votd

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.votd.api.VotdApi
import com.youversion.platform.core.votd.models.YouVersionVerseOfTheDay
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class VerseOfTheDayTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val mockVotdApi = mockk<VotdApi>()
    private var testBibleVersion =
        bibleVersion(copyright = "Public Domain", promotionalContent = "The King James Version")

    private fun bibleVersion(
        copyright: String?,
        promotionalContent: String?,
        textDirection: String? = null,
    ) = BibleVersion(
        id = 1,
        abbreviation = "KJV",
        localizedAbbreviation = "KJV",
        copyright = copyright,
        promotionalContent = promotionalContent,
        textDirection = textDirection,
        books =
            listOf(
                BibleBook(
                    id = "GEN",
                    title = "Genesis",
                    fullTitle = null,
                    abbreviation = "Gen",
                    canon = "old_testament",
                    chapters = null,
                ),
            ),
    )

    @Before
    fun setUp() {
        mockkObject(YouVersionApi)
        every { YouVersionApi.votd } returns mockVotdApi
        coEvery { mockVotdApi.verseOfTheDay(any()) } returns YouVersionVerseOfTheDay(day = 1, passageUsfm = "GEN.3.16")

        PlatformKoinGraph.start(
            listOf(
                module {
                    single {
                        mockk<BibleVersionRepository> {
                            coEvery { version(any()) } answers { testBibleVersion }
                        }
                    }
                    single {
                        mockk<BibleChapterRepository> {
                            coEvery { chapter(any()) } returns "<div data-usfm=\"GEN.3\"></div>"
                            coEvery { removeVersionChapters(any()) } returns Unit
                        }
                    }
                    single { BibleHighlightsRepository(api = mockk(relaxed = true)) }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
        unmockkObject(YouVersionApi)
    }

    private fun waitForBibleText() {
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }

    // ----- VerseOfTheDay (public)

    @Test
    fun `VerseOfTheDay shows no content when VOTD fails to load`() {
        coEvery { mockVotdApi.verseOfTheDay(any()) } throws Exception("VOTD failed")
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        composeTestRule.onNodeWithText("VERSE OF THE DAY", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `VerseOfTheDay shows icon when showIcon is true`() {
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1, showIcon = true) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Verse of the Day").assertIsDisplayed()
    }

    @Test
    fun `VerseOfTheDay hides icon when showIcon is false`() {
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1, showIcon = false) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Verse of the Day").assertDoesNotExist()
    }

    @Test
    fun `VerseOfTheDay invokes onShareClick when share button is clicked`() {
        var shareClicked = false
        composeTestRule.setContent {
            VerseOfTheDay(
                bibleVersionId = 1,
                onShareClick = { shareClicked = true },
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Share").performClick()
        assertTrue(shareClicked)
    }

    @Test
    fun `VerseOfTheDay invokes onFullChapterClick when full chapter button is clicked`() {
        var fullChapterClicked = false
        composeTestRule.setContent {
            VerseOfTheDay(
                bibleVersionId = 1,
                onFullChapterClick = { fullChapterClicked = true },
            )
        }
        waitForBibleText()
        composeTestRule.onNodeWithText("Full Chapter").performClick()
        assertTrue(fullChapterClicked)
    }

    @Test
    fun `VerseOfTheDay renders in dark mode`() {
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1, dark = true) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("VERSE OF THE DAY", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun `VerseOfTheDay renders in light mode`() {
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1, dark = false) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("VERSE OF THE DAY", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun `VerseOfTheDay displays bible version title`() {
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        waitForBibleText()
        composeTestRule.onNodeWithText("Genesis 3:16 KJV").assertIsDisplayed()
    }

    @Test
    fun `VerseOfTheDay displays the version copyright over its promotional content`() {
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        waitForBibleText()
        composeTestRule.onNodeWithText("Public Domain").assertIsDisplayed()
        composeTestRule.onNodeWithText("The King James Version").assertDoesNotExist()
    }

    @Test
    fun `VerseOfTheDay falls back to promotional content when the version has no copyright`() {
        testBibleVersion = bibleVersion(copyright = null, promotionalContent = "The King James Version")
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        waitForBibleText()
        composeTestRule.onNodeWithText("The King James Version").assertIsDisplayed()
    }

    @Test
    fun `VerseOfTheDay falls back to promotional content when the version's copyright is blank`() {
        testBibleVersion = bibleVersion(copyright = " ", promotionalContent = "The King James Version")
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        waitForBibleText()
        composeTestRule.onNodeWithText("The King James Version").assertIsDisplayed()
    }

    @Test
    fun `VerseOfTheDay shows no empty attribution when the version has neither copyright nor promotional content`() {
        testBibleVersion = bibleVersion(copyright = null, promotionalContent = null)
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        waitForBibleText()
        composeTestRule.onNodeWithText("Genesis 3:16 KJV").assertIsDisplayed()
        composeTestRule
            .onAllNodes(
                SemanticsMatcher("has empty text") { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.isEmpty() } == true
                },
            ).assertCountEquals(0)
    }

    // ----- CompactVerseOfTheDay (public)

    @Test
    fun `CompactVerseOfTheDay shows no content when VOTD fails to load`() {
        coEvery { mockVotdApi.verseOfTheDay(any()) } throws Exception("VOTD failed")
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1) }
        composeTestRule.onNodeWithText("VERSE OF THE DAY", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `CompactVerseOfTheDay shows icon when showIcon is true`() {
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1, showIcon = true) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Verse of the Day").assertIsDisplayed()
    }

    @Test
    fun `CompactVerseOfTheDay hides icon when showIcon is false`() {
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1, showIcon = false) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Verse of the Day").assertDoesNotExist()
    }

    @Test
    fun `CompactVerseOfTheDay renders in dark mode`() {
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1, dark = true) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("VERSE OF THE DAY", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun `CompactVerseOfTheDay renders in light mode`() {
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1, dark = false) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("VERSE OF THE DAY", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun `CompactVerseOfTheDay displays bible version title`() {
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Genesis 3:16 KJV").assertIsDisplayed()
    }

    @Test
    fun `CompactVerseOfTheDay displays the version copyright over its promotional content`() {
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Public Domain").assertExists()
        composeTestRule.onNodeWithText("The King James Version").assertDoesNotExist()
    }

    @Test
    fun `CompactVerseOfTheDay falls back to promotional content when the version has no copyright`() {
        testBibleVersion = bibleVersion(copyright = null, promotionalContent = "The King James Version")
        composeTestRule.setContent { CompactVerseOfTheDay(bibleVersionId = 1) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("The King James Version").assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `VerseOfTheDay lays out a right-to-left version's copyright right to left`() {
        testBibleVersion =
            bibleVersion(copyright = "Copyright © Biblica حقوق الطبع", promotionalContent = null, textDirection = "rtl")
        composeTestRule.setContent { VerseOfTheDay(bibleVersionId = 1) }
        composeTestRule.waitForIdle()
        val copyrightNode = composeTestRule.onNodeWithText("Copyright © Biblica حقوق الطبع").fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        copyrightNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layoutResults)
        val cardRight =
            composeTestRule
                .onNodeWithContentDescription(
                    "YouVersion Logo",
                ).fetchSemanticsNode()
                .boundsInRoot.right

        assertEquals(ResolvedTextDirection.Rtl, layoutResults.first().getParagraphDirection(0))
        assertEquals(cardRight, copyrightNode.boundsInRoot.right, absoluteTolerance = 1f)
    }
}
