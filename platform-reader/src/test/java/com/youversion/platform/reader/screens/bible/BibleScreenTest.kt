package com.youversion.platform.reader.screens.bible

import androidx.activity.ComponentDialog
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youversion.platform.core.Config
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleIntroRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.notes.domain.BibleChapterNotes
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.core.users.api.UsersApi
import com.youversion.platform.core.utilities.exceptions.BibleVersionApiException
import com.youversion.platform.reader.BibleReaderVerseAction
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.domain.NoteDraft
import com.youversion.platform.reader.domain.NoteQuestion
import com.youversion.platform.reader.sheets.HighlightColor
import com.youversion.platform.reader.sheets.HighlightSwatch
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleTextCategory
import com.youversion.platform.ui.views.rendering.BibleTextCategoryAttribute
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.clearAllMocks
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.util.UUID
import kotlin.math.absoluteValue
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BibleScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val mockVersionRepository = mockk<BibleVersionRepository>()
    private val mockChapterRepository = mockk<BibleChapterRepository>()
    private val mockIntroRepository = mockk<BibleIntroRepository>()

    private val defaultReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )

    private val genesisBook =
        BibleBook(
            id = "GEN",
            title = "Genesis",
            fullTitle = null,
            abbreviation = null,
            canon = null,
            chapters = null,
        )

    private val testVersion =
        BibleVersion(
            id = 1,
            abbreviation = "KJV",
            books = listOf(genesisBook),
            copyright = "Public Domain",
        )

    private val stateFlow =
        MutableStateFlow(
            BibleReaderViewModel.State(bibleReference = defaultReference),
        )

    private val paletteSwatches = HighlightColor.entries.map { HighlightSwatch(it.hexColor, it, isSelected = false) }

    private val mockViewModel =
        mockk<BibleReaderViewModel>(relaxed = true) {
            every { state } returns stateFlow
        }

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
        PlatformKoinGraph.start(
            listOf(
                module {
                    single { mockVersionRepository }
                    single { mockChapterRepository }
                    single { mockIntroRepository }
                    single { BibleHighlightsRepository(api = mockk(relaxed = true)) }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
        clearAllMocks()
        unmockkObject(BibleVersionRendering)
        BibleReaderTheme.selectedColorScheme.value = null
    }

    private fun stubSuccessfulTextLoad() {
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(mockk<BibleTextBlock>(relaxed = true))
    }

    private fun stubFailedTextLoad() {
        coEvery { mockVersionRepository.version(any()) } throws RuntimeException("Network error")
    }

    private fun stubNotPermittedTextLoad() {
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } throws BibleVersionApiException(BibleVersionApiException.Reason.NOT_PERMITTED)
    }

    private fun verseReference(verse: Int) =
        BibleReference(
            versionId = defaultReference.versionId,
            bookUSFM = defaultReference.bookUSFM,
            chapter = defaultReference.chapter,
            verse = verse,
        )

    /** Stubs the chapter as a single block, the way the platform renders verses that share a paragraph. */
    private fun stubParagraphOf(vararg verses: Pair<String, Int>) {
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns
            listOf(
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    rows = emptyList(),
                    text =
                        buildAnnotatedString {
                            verses.forEach { (verseText, verse) ->
                                val start = length
                                append(verseText)
                                addStringAnnotation(
                                    tag = BibleReferenceAttribute.NAME,
                                    annotation = "1:GEN:1:$verse",
                                    start = start,
                                    end = length,
                                )
                            }
                        },
                    chapter = 1,
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 8.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = emptyList(),
                ),
            )
    }

    private fun stubChapterOfVerses(verseCount: Int) {
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns
            (1..verseCount).map { verse ->
                val verseText = "Verse $verse"
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    rows = emptyList(),
                    text =
                        buildAnnotatedString {
                            append(verseText)
                            addStringAnnotation(
                                tag = BibleReferenceAttribute.NAME,
                                annotation = "1:GEN:1:$verse",
                                start = 0,
                                end = verseText.length,
                            )
                        },
                    chapter = 1,
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 8.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = emptyList(),
                )
            }
    }

    // region Book Name & Chapter Display

    @Test
    fun `displays book name when version is available`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("Genesis").assertIsDisplayed()
    }

    @Test
    fun `displays chapter number`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("1").assertIsDisplayed()
    }

    @Test
    fun `does not display book name or chapter number when version is null`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = null,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("Genesis").assertDoesNotExist()
        composeTestRule.onNodeWithText("1").assertDoesNotExist()
    }

    @Test
    fun `displays intro label when viewing intro`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                introBookUSFM = "GEN",
                introPassageId = "intro-1",
            )
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery { mockIntroRepository.introContent(any(), any()) } returns ""
        coEvery {
            BibleVersionRendering.introTextBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns emptyList()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("Intro").assertIsDisplayed()
    }

    @Test
    fun `displays passage selection with book and chapter`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("Genesis 1").assertIsDisplayed()
    }

    // endregion

    // region Copyright

    @Test
    fun `displays copyright when loading succeeds`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Public Domain").assertIsDisplayed()
    }

    @Test
    fun `displays promotional content when copyright is null`() {
        val versionWithPromo =
            BibleVersion(
                id = 1,
                abbreviation = "KJV",
                books = listOf(genesisBook),
                copyright = null,
                promotionalContent = "Promotional Info",
            )
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = versionWithPromo,
            )
        coEvery { mockVersionRepository.version(any()) } returns versionWithPromo
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(mockk<BibleTextBlock>(relaxed = true))

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Promotional Info").assertIsDisplayed()
    }

    @Test
    fun `displays promotional content when copyright is blank`() {
        val versionWithPromo =
            BibleVersion(
                id = 1,
                abbreviation = "KJV",
                books = listOf(genesisBook),
                copyright = " ",
                promotionalContent = "Promotional Info",
            )
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = versionWithPromo,
            )
        coEvery { mockVersionRepository.version(any()) } returns versionWithPromo
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(mockk<BibleTextBlock>(relaxed = true))

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Promotional Info").assertIsDisplayed()
    }

    @Test
    fun `does not display copyright when loading fails`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubFailedTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Public Domain").assertDoesNotExist()
    }

    // endregion

    // region Banners

    @Test
    fun `shows offline banner when loading fails`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubFailedTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule
            .onAllNodesWithText(
                "We’re having difficulties with your connection.",
                substring = true,
            )[0]
            .assertIsDisplayed()
    }

    @Test
    fun `shows version unavailable banner when not permitted`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubNotPermittedTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule
            .onAllNodesWithText(
                "Your previously selected Bible version is unavailable.",
                substring = true,
            )[0]
            .assertIsDisplayed()
    }

    @Test
    fun `does not show banner when loading succeeds`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithText(
                "We’re having difficulties with your connection.",
                substring = true,
            ).assertDoesNotExist()
        composeTestRule
            .onNodeWithText(
                "Your previously selected Bible version is unavailable.",
                substring = true,
            ).assertDoesNotExist()
    }

    @Test
    fun `banner dismisses when dismiss button is tapped`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubFailedTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Close").performClick()

        composeTestRule.waitUntil {
            composeTestRule
                .onAllNodesWithContentDescription("Close")
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }

    // endregion

    // region Sheets

    @Test
    fun `shows font settings sheet when showingFontList is true`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showingFontList = true,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Font").assertIsDisplayed()
    }

    @Test
    fun `tapping font button dispatches CloseFontSettings and invokes onFontsClick`() {
        var fontsClicked = false
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showingFontList = true,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = { fontsClicked = true },
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Untitled Serif").performClick()
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(BibleReaderViewModel.Action.CloseFontSettings) }
        assertTrue(fontsClicked)
    }

    @Test
    fun `tapping theme dispatches SetReaderTheme action`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showingFontList = true,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_2").performClick()
        composeTestRule.waitForIdle()

        verify {
            mockViewModel.onAction(match { it is BibleReaderViewModel.Action.SetReaderTheme })
        }
    }

    @Test
    fun `tapping footnote dispatches OpenFootnotes and sheet displays`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )

        val footnoteText =
            buildAnnotatedString {
                append("This is a footnote")
                addStringAnnotation(
                    tag = BibleReferenceAttribute.NAME,
                    annotation = "1:GEN:1:1",
                    start = 0,
                    end = 18,
                )
            }
        val block =
            BibleTextBlock(
                id = UUID.randomUUID(),
                rows = emptyList(),
                text =
                    buildAnnotatedString {
                        append("※")
                        addStringAnnotation(
                            tag = BibleReferenceAttribute.NAME,
                            annotation = "1:GEN:1:1",
                            start = 0,
                            end = 1,
                        )
                        addStringAnnotation(
                            tag = BibleTextCategoryAttribute.NAME,
                            annotation = BibleTextCategory.FOOTNOTE_MARKER.name,
                            start = 0,
                            end = 1,
                        )
                    },
                chapter = 1,
                firstLineHeadIndent = 0,
                headIndent = 0,
                marginTop = 8.dp,
                marginBottom = 0.dp,
                alignment = TextAlign.Start,
                footnotes = listOf(footnoteText),
            )
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(block)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("※").performTouchInput { click(centerLeft) }
        composeTestRule.waitForIdle()

        verify {
            mockViewModel.onAction(match { it is BibleReaderViewModel.Action.OpenFootnotes })
        }

        stateFlow.value =
            stateFlow.value.copy(
                showingFootnotes = true,
                footnotes = listOf(AnnotatedString("Test footnote")),
                footnotesReference = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1),
            )
        composeTestRule.waitForIdle()
        // The sheet re-renders footnotes at a fixed size instead of showing the state's list directly.
        composeTestRule.onNodeWithText("This is a footnote").assertIsDisplayed()
    }

    @Test
    fun `tapping intro footnote dispatches OpenIntroFootnotes and sheet displays`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                introBookUSFM = "GEN",
                introPassageId = "intro-1",
            )

        val footnoteText =
            buildAnnotatedString {
                append("Intro footnote text")
            }
        val block =
            BibleTextBlock(
                id = UUID.randomUUID(),
                rows = emptyList(),
                text =
                    buildAnnotatedString {
                        append("※")
                        addStringAnnotation(
                            tag = BibleTextCategoryAttribute.NAME,
                            annotation = BibleTextCategory.FOOTNOTE_IMAGE.name,
                            start = 0,
                            end = 1,
                        )
                    },
                chapter = 1,
                firstLineHeadIndent = 0,
                headIndent = 0,
                marginTop = 8.dp,
                marginBottom = 0.dp,
                alignment = TextAlign.Start,
                footnotes = listOf(footnoteText),
            )
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery { mockIntroRepository.introContent(any(), any()) } returns ""
        coEvery {
            BibleVersionRendering.introTextBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(block)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("※").performTouchInput { click(centerLeft) }
        composeTestRule.waitForIdle()

        verify {
            mockViewModel.onAction(match { it is BibleReaderViewModel.Action.OpenIntroFootnotes })
        }

        stateFlow.value =
            stateFlow.value.copy(
                showingIntroFootnotes = true,
                introFootnotes = listOf(AnnotatedString("Test intro footnote")),
            )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Test intro footnote").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @org.robolectric.annotation.Config(sdk = [34])
    fun `the intro footnotes sheet reads a right-to-left version right to left`() {
        stubSuccessfulTextLoad()
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = BibleVersion(id = 1, books = listOf(genesisBook), textDirection = "rtl"),
                showingIntroFootnotes = true,
                introFootnotes = listOf(AnnotatedString("Selah שלום")),
            )

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }
        composeTestRule.waitForIdle()

        val layoutResults = mutableListOf<TextLayoutResult>()
        composeTestRule
            .onNodeWithText("Selah שלום")
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layoutResults)
        assertEquals(ResolvedTextDirection.Rtl, layoutResults.first().getParagraphDirection(0))
    }

    // endregion

    // region Text Color

    @Test
    fun `scripture is colored with the theme's onBackground`() {
        stubSuccessfulTextLoad()
        stateFlow.value = BibleReaderViewModel.State(bibleReference = defaultReference, bibleVersion = testVersion)
        // MockK hands value-class arguments over unboxed, so Color arrives as its packed Long.
        var textColorBits: Any? = null
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            textColorBits = args[6]
            listOf(mockk<BibleTextBlock>(relaxed = true))
        }

        composeTestRule.setContent {
            MaterialTheme(colorScheme = lightColorScheme(onBackground = Color.Magenta)) {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
        }
        composeTestRule.waitUntil { textColorBits != null }

        assertEquals(Color.Magenta.value.toLong(), textColorBits)
    }

    // endregion

    // region Verse Tap Sign-In Gate

    private fun stubVersionWithTappableVerse() {
        val block =
            BibleTextBlock(
                id = UUID.randomUUID(),
                rows = emptyList(),
                text =
                    buildAnnotatedString {
                        append("In the beginning")
                        addStringAnnotation(
                            tag = BibleReferenceAttribute.NAME,
                            annotation = "1:GEN:1:1",
                            start = 0,
                            end = 16,
                        )
                    },
                chapter = 1,
                firstLineHeadIndent = 0,
                headIndent = 0,
                marginTop = 8.dp,
                marginBottom = 0.dp,
                alignment = TextAlign.Start,
                footnotes = emptyList(),
            )
        coEvery { mockVersionRepository.version(any()) } returns testVersion
        coEvery {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } returns listOf(block)
    }

    @Test
    fun `verse tap dispatches OnVerseTap when signed in`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubVersionWithTappableVerse()

        mockkObject(YouVersionPlatformConfiguration)
        mockkObject(YouVersionApi)
        val configStateFlow =
            MutableStateFlow(
                Config(
                    appKey = "test",
                    authCallback = "",
                    apiHost = "",
                    hostEnv = null,
                    installId = null,
                    accessToken = "token",
                    refreshToken = null,
                    idToken = null,
                    expiryDate = null,
                ),
            )
        every { YouVersionPlatformConfiguration.configState } returns configStateFlow
        val mockUsersApi = mockk<UsersApi>(relaxed = true)
        every { YouVersionApi.users } returns mockUsersApi

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }

            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("In the beginning").performTouchInput { click(centerLeft) }
            composeTestRule.waitForIdle()

            verify {
                mockViewModel.onAction(match { it is BibleReaderViewModel.Action.OnVerseTap })
            }
        } finally {
            unmockkObject(YouVersionPlatformConfiguration)
            unmockkObject(YouVersionApi)
        }
    }

    @Test
    fun `verse tap dispatches OnVerseTap when not signed in so copy and share stay available`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubVersionWithTappableVerse()

        mockkObject(YouVersionPlatformConfiguration)
        mockkObject(YouVersionApi)
        val configStateFlow =
            MutableStateFlow(
                Config(
                    appKey = "test",
                    authCallback = "",
                    apiHost = "",
                    hostEnv = null,
                    installId = null,
                    accessToken = null,
                    refreshToken = null,
                    idToken = null,
                    expiryDate = null,
                ),
            )
        every { YouVersionPlatformConfiguration.configState } returns configStateFlow
        val mockUsersApi = mockk<UsersApi>(relaxed = true)
        every { YouVersionApi.users } returns mockUsersApi

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }

            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("In the beginning").performTouchInput { click(centerLeft) }
            composeTestRule.waitForIdle()

            verify {
                mockViewModel.onAction(match { it is BibleReaderViewModel.Action.OnVerseTap })
            }
        } finally {
            unmockkObject(YouVersionPlatformConfiguration)
            unmockkObject(YouVersionApi)
        }
    }

    // endregion

    // region Sign-Out Confirmation

    private lateinit var mockUsersApi: UsersApi

    private fun stubSignedInConfig() {
        mockkObject(YouVersionPlatformConfiguration)
        mockkObject(YouVersionApi)
        val configStateFlow =
            MutableStateFlow(
                Config(
                    appKey = "test",
                    authCallback = "",
                    apiHost = "",
                    hostEnv = null,
                    installId = null,
                    accessToken = "token",
                    refreshToken = null,
                    idToken = null,
                    expiryDate = null,
                ),
            )
        every { YouVersionPlatformConfiguration.configState } returns configStateFlow
        every { YouVersionPlatformConfiguration.clearAuthData() } returns Unit
        coEvery { YouVersionApi.hasValidToken() } returns true
        mockUsersApi = mockk(relaxed = true)
        every { YouVersionApi.users } returns mockUsersApi
    }

    private fun cleanUpSignedInConfig() {
        unmockkObject(YouVersionPlatformConfiguration)
        unmockkObject(YouVersionApi)
    }

    private fun stubConfig(
        isSignedIn: Boolean,
        isSignInEnabled: Boolean,
        signInPromptMessage: String? = null,
    ) {
        mockkObject(YouVersionPlatformConfiguration)
        mockkObject(YouVersionApi)
        val config =
            Config(
                appKey = "test",
                authCallback = "",
                apiHost = "",
                hostEnv = null,
                installId = null,
                accessToken = if (isSignedIn) "token" else null,
                refreshToken = null,
                idToken = null,
                expiryDate = null,
                isSignInEnabled = isSignInEnabled,
                appName = "Test App",
                signInPromptMessage = signInPromptMessage,
            )
        every { YouVersionPlatformConfiguration.configState } returns MutableStateFlow(config)
        coEvery { YouVersionApi.hasValidToken() } returns true
        mockUsersApi = mockk(relaxed = true)
        every { YouVersionApi.users } returns mockUsersApi
        stateFlow.value = stateFlow.value.copy(isSignedIn = isSignedIn, isSignInEnabled = isSignInEnabled)
    }

    private fun showVerseActionSheet() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(defaultReference),
                highlightSwatches = paletteSwatches,
            )
        stubSuccessfulTextLoad()
    }

    @Test
    fun `highlight colors are offered to a signed-out reader when sign-in is available`() {
        showVerseActionSheet()
        stubConfig(isSignedIn = false, isSignInEnabled = true)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithContentDescription("Add yellow highlight").assertExists()
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `tapping a highlight color while signed out dispatches it so the view model can defer it`() {
        showVerseActionSheet()
        stubConfig(isSignedIn = false, isSignInEnabled = true)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithContentDescription("Add yellow highlight").performClick()
            composeTestRule.waitForIdle()

            verify { mockViewModel.onAction(match { it is BibleReaderViewModel.Action.AddHighlight }) }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `the sign-in prompt is shown when the view model requests sign-in`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(defaultReference),
                shouldStartSignIn = true,
            )
        stubSuccessfulTextLoad()
        stubConfig(isSignedIn = false, isSignInEnabled = true, signInPromptMessage = "Keep your highlights")

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("Keep your highlights").assertExists()
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `leaving the reader while sign-in is open does not report the sign-in as completed`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                shouldStartSignIn = true,
            )
        stubSuccessfulTextLoad()
        stubConfig(isSignedIn = false, isSignInEnabled = true)
        every { YouVersionPlatformConfiguration.appKey } returns "test"
        val registry = UnansweredActivityResultRegistry()
        val registryOwner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = registry
            }
        var showsReader by mutableStateOf(true)

        try {
            composeTestRule.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                    if (showsReader) {
                        BibleScreen(
                            viewModel = mockViewModel,
                            searchViewModel = viewModel(),
                            signInViewModel = viewModel(),
                            onReferencesClick = {},
                            onVersionsClick = {},
                            onFontsClick = {},
                        )
                    }
                }
            }
            composeTestRule.onNodeWithText("Yes Please").performClick()
            composeTestRule.waitForIdle()
            assertTrue(registry.hasLaunched)

            showsReader = false
            composeTestRule.waitForIdle()

            verify(exactly = 0) { mockViewModel.onAction(BibleReaderViewModel.Action.SignInCompleted) }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `a sign-in that fails shows the error and still reports the sign-in as finished`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                shouldStartSignIn = true,
            )
        stubSuccessfulTextLoad()
        stubConfig(isSignedIn = false, isSignInEnabled = true)
        every { YouVersionPlatformConfiguration.appKey } returns null

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.onNodeWithText("Yes Please").performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("Sign-In Failed").assertExists()
            verify { mockViewModel.onAction(BibleReaderViewModel.Action.SignInCompleted) }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `highlight colors are withheld from a signed-out reader when sign-in is disabled`() {
        showVerseActionSheet()
        stubConfig(isSignedIn = false, isSignInEnabled = false)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithContentDescription("Add yellow highlight").assertDoesNotExist()
            composeTestRule.onNodeWithContentDescription("Copy").assertExists()
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `no sheet opens when highlighting is the only action and the reader cannot sign in`() {
        showVerseActionSheet()
        stubConfig(isSignedIn = false, isSignInEnabled = false)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    verseActions = listOf(BibleReaderVerseAction.Highlight),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("verse_action_sheet").assertIsNotDisplayed()
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `the data exchange confirmation renders and Continue dispatches ConfirmDataExchange`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(defaultReference),
                showsDataExchangeConfirmation = true,
            )
        stubSuccessfulTextLoad()
        stubConfig(isSignedIn = true, isSignInEnabled = true)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("Allow this app to save highlights with YouVersion?").assertExists()
            composeTestRule.onNodeWithText("Continue").performClick()

            verify { mockViewModel.onAction(BibleReaderViewModel.Action.ConfirmDataExchange) }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `the data exchange confirmation Cancel dispatches CancelDataExchange`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(defaultReference),
                showsDataExchangeConfirmation = true,
            )
        stubSuccessfulTextLoad()
        stubConfig(isSignedIn = true, isSignInEnabled = true)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("Cancel").performClick()

            verify { mockViewModel.onAction(BibleReaderViewModel.Action.CancelDataExchange) }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `sign out shows confirmation alert and cancel dismisses it`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()
        stubSignedInConfig()

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }

            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithContentDescription("More").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onAllNodesWithText("Sign out")[0].performClick()
            composeTestRule.waitForIdle()

            composeTestRule
                .onNodeWithText("Are you sure you want to sign out", substring = true)
                .assertIsDisplayed()

            composeTestRule.onNodeWithText("Cancel").performClick()
            composeTestRule.waitForIdle()

            composeTestRule
                .onNodeWithText("Are you sure you want to sign out", substring = true)
                .assertDoesNotExist()
            verify(exactly = 0) { mockUsersApi.signOut() }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `sign out confirmation triggers sign out`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()
        stubSignedInConfig()

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }

            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithContentDescription("More").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onAllNodesWithText("Sign out")[0].performClick()
            composeTestRule.waitForIdle()

            composeTestRule
                .onNodeWithText("Are you sure you want to sign out", substring = true)
                .assertIsDisplayed()

            composeTestRule.onAllNodesWithText("Sign out")[1].performClick()
            composeTestRule.waitForIdle()

            verify { mockUsersApi.signOut() }
        } finally {
            cleanUpSignedInConfig()
        }
    }

    // endregion

    // region Verse Action Sheet

    @Test
    fun `verse action sheet shows when showsVerseActionSheet is true`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)),
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitUntil {
            composeTestRule
                .onAllNodesWithContentDescription("Copy")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription("Copy").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Share").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `Save shows the count of loaded notes touching the selection`() {
        fun note(
            id: String,
            vararg verses: Int,
        ) = Note(id, null, "", null, verses.map(::verseReference), null, null, NoteStatus.PRIVATE, null, null)
        showVerseActionSheet()
        stateFlow.update {
            it.copy(
                selectedVerses = setOf(verseReference(1), verseReference(2)),
                chapterNotes =
                    BibleChapterNotes(
                        chapter = defaultReference,
                        sessionId = "session-a",
                        notes = listOf(note("first", 1), note("both", 1, 2), note("unrelated", 5)),
                        changeCount = 0,
                    ),
            )
        }
        stubConfig(isSignedIn = false, isSignInEnabled = true)

        try {
            composeTestRule.setContent {
                BibleScreen(
                    viewModel = mockViewModel,
                    searchViewModel = viewModel(),
                    signInViewModel = viewModel(),
                    onReferencesClick = {},
                    onVersionsClick = {},
                    onFontsClick = {},
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithContentDescription("Previously Saved 2").assertExists()
        } finally {
            cleanUpSignedInConfig()
        }
    }

    @Test
    fun `a list-only reader with read notes and no sign-in sees saved notes that cannot be acted on`() {
        val note =
            Note("n1", null, "Saved", null, listOf(verseReference(1)), null, null, NoteStatus.PRIVATE, null, null)
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                isSignedIn = true,
                isSignInEnabled = false,
                isWriteNotesGranted = false,
                noteDraft =
                    NoteDraft(
                        references = listOf(verseReference(1)),
                        selection = setOf(verseReference(1)),
                        referenceTitle = "Genesis 1:1",
                        sessionId = "session-a",
                        savedNotes = listOf(note),
                        isSavedNotesOnly = true,
                    ),
            )
        stubSuccessfulTextLoad()
        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        val card = composeTestRule.onNodeWithTag("saved_note_card")
        card.assertIsDisplayed()
        card.performClick()
        verify(exactly = 0) { mockViewModel.onAction(match { it is BibleReaderViewModel.Action.EditSavedNote }) }
        card.performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()
    }

    @Test
    fun `an edited note's Cancel and system Back reach the reader as Back, and dismissing it as Close`() {
        val note =
            Note("n1", null, "Saved", null, listOf(verseReference(1)), null, null, NoteStatus.PRIVATE, null, null)
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                noteDraft =
                    NoteDraft(
                        references = listOf(verseReference(1)),
                        selection = setOf(verseReference(1)),
                        referenceTitle = "Genesis 1:1",
                        sessionId = "session-a",
                        savedNotes = listOf(note),
                    ).editing(note),
            )
        stubSuccessfulTextLoad()
        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithTag("note_cancel_button").performClick()
        composeTestRule.runOnUiThread {
            (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()
        composeTestRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeTestRule.waitForIdle()

        verify(exactly = 2) { mockViewModel.onAction(BibleReaderViewModel.Action.RequestNoteBack) }
        verify(exactly = 1) { mockViewModel.onAction(BibleReaderViewModel.Action.RequestDismissNote) }
    }

    @Test
    fun `a tapped saved note and the replace question reach the reader with the field's text`() {
        val note =
            Note("n1", null, "Saved", null, listOf(verseReference(1)), null, null, NoteStatus.PRIVATE, null, null)
        val composing =
            NoteDraft(
                references = listOf(verseReference(1)),
                selection = setOf(verseReference(1)),
                referenceTitle = "Genesis 1:1",
                sessionId = "session-a",
                savedNotes = listOf(note),
            )
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                isSignedIn = true,
                isWriteNotesGranted = true,
                noteDraft = composing,
            )
        stubSuccessfulTextLoad()
        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        verify {
            mockViewModel.onAction(BibleReaderViewModel.Action.EditSavedNote(composing.viewKey, "", note))
        }
        stateFlow.update {
            it.copy(noteDraft = composing.copy(content = "typed", pendingQuestion = NoteQuestion.Replace(note.id)))
        }
        composeTestRule.onNodeWithText("Replace").performClick()
        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Replace"))).performClick()

        verify(exactly = 1) { mockViewModel.onAction(BibleReaderViewModel.Action.ConfirmReplaceNote) }
        verify(exactly = 1) { mockViewModel.onAction(BibleReaderViewModel.Action.CancelReplaceNote) }
    }

    @Test
    fun `highlight picker gains a remove affordance when the swatches in state change`() {
        showVerseActionSheet()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitUntil {
            composeTestRule
                .onAllNodesWithContentDescription("Copy")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription("Remove yellow highlight").assertDoesNotExist()

        stateFlow.update { state ->
            state.copy(
                highlightSwatches =
                    paletteSwatches.map {
                        it.copy(
                            isSelected =
                                it.highlightColor == HighlightColor.Yellow,
                        )
                    },
            )
        }

        composeTestRule.waitUntil {
            composeTestRule
                .onAllNodesWithContentDescription("Remove yellow highlight")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription("Remove yellow highlight").assertIsDisplayed()
    }

    @Test
    fun `verse action sheet is hidden when showsVerseActionSheet is false`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = false,
                selectedVerses = emptySet(),
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Copy").assertIsNotDisplayed()
    }

    @Test
    fun `clears verse selection when bottom sheet is dismissed`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)),
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitUntil {
            composeTestRule
                .onAllNodesWithContentDescription("Copy")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription("Copy").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("verse_action_sheet").performTouchInput {
            swipeDown(startY = 0f, endY = height.toFloat())
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Copy").assertIsNotDisplayed()

        verify { mockViewModel.onAction(BibleReaderViewModel.Action.ClearVerseSelection) }
    }

    /**
     * Showing the sheet clears the selection once on its own, as the sheet settles open, so only what the tap
     * itself dispatches is recorded.
     */
    private fun showSheetAndForgetItsOwnActions() {
        composeTestRule.waitUntil {
            composeTestRule
                .onAllNodesWithContentDescription("Copy")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.waitForIdle()
        clearMocks(mockViewModel, answers = false, childMocks = false)
    }

    @Test
    fun `a tap no verse took clears the selection`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)),
            )
        stubVersionWithTappableVerse()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }
        showSheetAndForgetItsOwnActions()

        composeTestRule.onNodeWithText("Genesis").performClick()
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(BibleReaderViewModel.Action.ClearVerseSelection) }
    }

    /** The dismissing tap is read off the reader rather than the scrim so a second verse can still be added. */
    @Test
    fun `a tap on a verse adds to the selection rather than clearing it`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                showsVerseActionSheet = true,
                selectedVerses = setOf(BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)),
            )
        stubVersionWithTappableVerse()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }
        showSheetAndForgetItsOwnActions()

        composeTestRule.onNodeWithText("In the beginning").performTouchInput { click(centerLeft) }
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(match { it is BibleReaderViewModel.Action.OnVerseTap }) }
        verify(exactly = 0) {
            mockViewModel.onAction(BibleReaderViewModel.Action.ClearVerseSelection)
        }
    }

    // endregion

    // region Bottom Bar

    @Test
    fun `renders bottom bar when provided`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                bottomBar = { Text("Bottom Bar Content") },
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("Bottom Bar Content").assertIsDisplayed()
    }

    @Test
    fun `does not render bottom bar when null`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                bottomBar = null,
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithText("Bottom Bar Content").assertDoesNotExist()
    }

    // endregion

    // region Passage Selection

    @Test
    fun `previous chapter button dispatches GoToPreviousChapter action`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Previous chapter").performClick()

        verify { mockViewModel.onAction(BibleReaderViewModel.Action.GoToPreviousChapter) }
    }

    @Test
    fun `next chapter button dispatches GoToNextChapter action`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubSuccessfulTextLoad()

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Next chapter").performClick()

        verify { mockViewModel.onAction(BibleReaderViewModel.Action.GoToNextChapter) }
    }

    // endregion

    // region Scroll Target

    @Test
    fun `blocks far down a long chapter are not composed until scrolled to`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Verse 1").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithText("Verse 60").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a reference staged before the chapter loads arrives scrolled to that verse`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                scrollTargetReference = verseReference(40),
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Verse 40").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithText("Verse 1").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a staged verse deep in a long block is scrolled to, not just the block holding it`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                scrollTargetReference = verseReference(40),
            )
        stubParagraphOf(*(1..60).map { "Verse $it\n" to it }.toTypedArray())

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        val listTop = composeTestRule.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot().top
        val block = composeTestRule.onNodeWithText("Verse 40", substring = true)
        val layouts = mutableListOf<TextLayoutResult>()
        block.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val verseLine = layout.getLineForOffset(layout.layoutInput.text.indexOf("Verse 40"))
        val verseTop =
            block.getUnclippedBoundsInRoot().top +
                with(composeTestRule.density) { layout.getLineTop(verseLine).toDp() }
        assertTrue(
            (verseTop - listTop).value.absoluteValue < 1f,
            "verse 40's line should sit at the list's top ($listTop), but it sits at $verseTop",
        )
    }

    @Test
    fun `the staged verse is consumed once and does not re-fire on recomposition`() {
        every { mockViewModel.onAction(BibleReaderViewModel.Action.ScrollTargetReached) } answers {
            stateFlow.value = stateFlow.value.copy(scrollTargetReference = null)
        }
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                scrollTargetReference = verseReference(40),
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        stateFlow.value = stateFlow.value.copy(selectedVerses = setOf(verseReference(2)))
        composeTestRule.waitForIdle()

        verify(exactly = 1) { mockViewModel.onAction(BibleReaderViewModel.Action.ScrollTargetReached) }
    }

    @Test
    fun `a staged verse the loaded chapter has no block for is consumed rather than left staged`() {
        every { mockViewModel.onAction(BibleReaderViewModel.Action.ScrollTargetReached) } answers {
            stateFlow.value = stateFlow.value.copy(scrollTargetReference = null)
        }
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                scrollTargetReference = verseReference(99),
            )
        stubChapterOfVerses(3)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        verify(exactly = 1) { mockViewModel.onAction(BibleReaderViewModel.Action.ScrollTargetReached) }
    }

    @Test
    fun `a staged verse the chapter has no block for lifts the focus and opens the chapter at the top`() {
        every { mockViewModel.onAction(BibleReaderViewModel.Action.ScrollTargetReached) } answers {
            stateFlow.value = stateFlow.value.copy(scrollTargetReference = null)
        }
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                scrollTargetReference = verseReference(40),
                focusedReference = verseReference(40),
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()
        stateFlow.value =
            stateFlow.value.copy(
                scrollTargetReference = verseReference(99),
                focusedReference = verseReference(99),
            )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Verse 1").assertIsDisplayed()
        verify { mockViewModel.onAction(BibleReaderViewModel.Action.ClearFocusedReference) }
    }

    @Test
    fun `a reference staged for the chapter on display scrolls to it without reloading`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        stateFlow.value = stateFlow.value.copy(scrollTargetReference = verseReference(40))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Verse 40").assertIsDisplayed()
        coVerify(exactly = 1) {
            BibleVersionRendering.textBlocks(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        }
    }

    // endregion

    // region Focused Reference

    @Test
    fun `only the block covering the focused verse is left undimmed, asserted by tag since alpha is not observable`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                focusedReference = verseReference(2),
            )
        stubChapterOfVerses(3)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        assertEquals(1, composeTestRule.onAllNodesWithTag("focused_block").fetchSemanticsNodes().size)
        assertEquals(2, composeTestRule.onAllNodesWithTag("dimmed_block").fetchSemanticsNodes().size)
    }

    @Test
    fun `the verses sharing a block with the focused one are dimmed alongside the rest of the chapter`() {
        val firstVerse = "Behold, I am coming soon! "
        val secondVerse = "I am the Alpha and the Omega."
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                focusedReference = verseReference(2),
            )
        stubParagraphOf(firstVerse to 1, secondVerse to 2)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        val drawn =
            composeTestRule
                .onNodeWithText(firstVerse + secondVerse)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .first()
        val dimmed = drawn.spanStyles.filter { (it.item.color.alpha) < 1f }
        assertEquals(listOf(0 to firstVerse.length), dimmed.map { it.start to it.end })
    }

    @Test
    fun `the dim is still drawn a frame after the focus lifts, so it has one to fade out over`() {
        val firstVerse = "Behold, I am coming soon! "
        val secondVerse = "I am the Alpha and the Omega."
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                focusedReference = verseReference(2),
            )
        stubParagraphOf(firstVerse to 1, secondVerse to 2)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        stateFlow.value = stateFlow.value.copy(focusedReference = null)
        repeat(2) { composeTestRule.mainClock.advanceTimeByFrame() }

        val drawn =
            composeTestRule
                .onNodeWithText(firstVerse + secondVerse)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .first()
        assertTrue(drawn.spanStyles.any { it.item.color.alpha < 1f })
    }

    @Test
    fun `a focused verse the chapter renders no block for dims nothing`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                focusedReference = verseReference(99),
            )
        stubChapterOfVerses(3)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        assertTrue(composeTestRule.onAllNodesWithTag("dimmed_block").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("focused_block").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `no block is dimmed while nothing is focused`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
            )
        stubChapterOfVerses(3)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        assertTrue(composeTestRule.onAllNodesWithTag("dimmed_block").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("focused_block").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a deliberate drag lifts the focus`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                focusedReference = verseReference(2),
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()

        verify { mockViewModel.onAction(BibleReaderViewModel.Action.ClearFocusedReference) }
    }

    @Test
    fun `the scroll that delivers the reader to the verse does not lift the focus`() {
        stateFlow.value =
            BibleReaderViewModel.State(
                bibleReference = defaultReference,
                bibleVersion = testVersion,
                scrollTargetReference = verseReference(40),
                focusedReference = verseReference(40),
            )
        stubChapterOfVerses(60)

        composeTestRule.setContent {
            BibleScreen(
                viewModel = mockViewModel,
                searchViewModel = viewModel(),
                signInViewModel = viewModel(),
                onReferencesClick = {},
                onVersionsClick = {},
                onFontsClick = {},
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Verse 40").assertIsDisplayed()
        verify(exactly = 0) { mockViewModel.onAction(BibleReaderViewModel.Action.ClearFocusedReference) }
    }

    // endregion
}

private class UnansweredActivityResultRegistry : ActivityResultRegistry() {
    var hasLaunched = false
        private set

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
        hasLaunched = true
    }
}
