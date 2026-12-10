package com.youversion.platform.reader.sheets

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.Charcoal
import com.youversion.platform.ui.theme.PureWhite
import com.youversion.platform.ui.theme.ReaderColorScheme
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.coVerify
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
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BibleReaderFootnotesSheetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val mockVersionRepository =
        mockk<BibleVersionRepository> {
            coEvery { version(any()) } returns BibleVersion(id = 1)
        }

    private val mockChapterRepository = mockk<BibleChapterRepository>(relaxed = true)

    private val testVersion =
        BibleVersion(
            id = 1,
            localizedAbbreviation = "NIV",
            books =
                listOf(
                    BibleBook(
                        id = "GEN",
                        title = "Genesis",
                        fullTitle = null,
                        abbreviation = null,
                        canon = null,
                        chapters = null,
                    ),
                ),
        )

    private val testReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )

    private val testVerseReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
            verse = 3,
        )

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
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
        } returns emptyList()

        PlatformKoinGraph.start(
            listOf(
                module {
                    single<BibleVersionRepository> { mockVersionRepository }
                    single<BibleChapterRepository> { mockChapterRepository }
                    single { BibleHighlightsRepository(api = mockk(relaxed = true)) }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
        unmockkObject(BibleVersionRendering)
    }

    private fun renderSheet(
        version: BibleVersion? = testVersion,
        reference: BibleReference? = testReference,
        footnotes: List<AnnotatedString> = emptyList(),
        readerColorScheme: ReaderColorScheme? = null,
        onDismissRequest: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme(readerColorScheme = readerColorScheme) {
                BibleReaderFootnotesSheet(
                    onDismissRequest = onDismissRequest,
                    version = version,
                    reference = reference,
                    footnotes = footnotes,
                )
            }
        }
    }

    private fun stubRenderedFootnotes(footnotes: List<AnnotatedString>) {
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
            listOf(
                BibleTextBlock(
                    id = UUID.randomUUID(),
                    rows = emptyList(),
                    text = AnnotatedString(""),
                    chapter = 1,
                    firstLineHeadIndent = 0,
                    headIndent = 0,
                    marginTop = 0.dp,
                    marginBottom = 0.dp,
                    alignment = TextAlign.Start,
                    footnotes = footnotes,
                ),
            )
    }

    private fun footnoteFor(
        reference: BibleReference,
        text: String,
    ) = buildAnnotatedString {
        append(text)
        addStringAnnotation(
            tag = BibleReferenceAttribute.NAME,
            annotation = "${reference.versionId}:${reference.bookUSFM}:${reference.chapter}:${reference.verseStart}",
            start = 0,
            end = text.length,
        )
    }

    private fun renderFootnotes(
        footnotes: List<AnnotatedString>,
        isVersionRightToLeft: Boolean = false,
        deviceDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides deviceDirection) {
                    Footnotes(footnotes = footnotes, isVersionRightToLeft = isVersionRightToLeft)
                }
            }
        }
    }

    private fun textLayout(
        text: String,
        substring: Boolean = false,
    ): TextLayoutResult {
        val layoutResults = mutableListOf<TextLayoutResult>()
        composeTestRule
            .onNodeWithText(text, substring = substring)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layoutResults)
        return layoutResults.first()
    }

    // ----- Header

    @Test
    fun `displays version title and reference when both are non-null`() {
        renderSheet(
            version = testVersion,
            reference = testReference,
        )

        composeTestRule
            .onNodeWithText("Genesis 1 NIV", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `hides header when version is null`() {
        renderSheet(
            version = null,
            reference = testReference,
        )

        composeTestRule
            .onNodeWithText("NIV", substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun `hides header when reference is null`() {
        renderSheet(
            version = testVersion,
            reference = null,
        )

        composeTestRule
            .onNodeWithText("Genesis 1 NIV", substring = true)
            .assertDoesNotExist()
    }

    // ----- Footnotes

    @Test
    fun `renders lettered enumeration for each footnote`() {
        renderFootnotes(
            footnotes =
                listOf(
                    AnnotatedString("First footnote"),
                    AnnotatedString("Second footnote"),
                    AnnotatedString("Third footnote"),
                ),
        )

        composeTestRule.onNodeWithText("a.").assertIsDisplayed()
        composeTestRule.onNodeWithText("b.").assertIsDisplayed()
        composeTestRule.onNodeWithText("c.").assertIsDisplayed()
    }

    @Test
    fun `renders dividers separating footnotes`() {
        renderFootnotes(
            footnotes =
                listOf(
                    AnnotatedString("First footnote"),
                    AnnotatedString("Second footnote"),
                    AnnotatedString("Third footnote"),
                ),
        )

        composeTestRule
            .onAllNodesWithTag("footnote_divider")
            .assertCountEquals(4)
    }

    @Test
    fun `renders all footnote texts`() {
        renderFootnotes(
            footnotes =
                listOf(
                    AnnotatedString("First footnote"),
                    AnnotatedString("Second footnote"),
                    AnnotatedString("Third footnote"),
                ),
        )

        composeTestRule.onNodeWithText("First footnote").assertIsDisplayed()
        composeTestRule.onNodeWithText("Second footnote").assertIsDisplayed()
        composeTestRule.onNodeWithText("Third footnote").assertIsDisplayed()
    }

    // ----- Re-rendering

    @Test
    fun `shows re-rendered footnotes when an annotation matches the reference`() {
        stubRenderedFootnotes(listOf(footnoteFor(testVerseReference, "Re-rendered footnote")))

        renderSheet(
            reference = testVerseReference,
            footnotes = listOf(AnnotatedString("Passed-in footnote")),
        )

        composeTestRule.onNodeWithText("Re-rendered footnote").assertIsDisplayed()
        composeTestRule.onNodeWithText("Passed-in footnote").assertDoesNotExist()
    }

    @Test
    fun `keeps passed-in footnotes when no annotation matches the reference`() {
        val otherVerse = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 9)
        stubRenderedFootnotes(listOf(footnoteFor(otherVerse, "Other verse footnote")))

        renderSheet(
            reference = testVerseReference,
            footnotes = listOf(AnnotatedString("Passed-in footnote")),
        )

        composeTestRule.onNodeWithText("Passed-in footnote").assertIsDisplayed()
        composeTestRule.onNodeWithText("Other verse footnote").assertDoesNotExist()
    }

    @Test
    fun `renders the chapter once for both the passage and its footnotes`() {
        stubRenderedFootnotes(listOf(footnoteFor(testVerseReference, "Re-rendered footnote")))

        renderSheet(reference = testVerseReference)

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

    private fun renderVerseWithWordsOfChrist(readerColorScheme: ReaderColorScheme) {
        unmockkObject(BibleVersionRendering)
        coEvery { mockChapterRepository.chapter(any()) } returns
            """<div><div class="p"><span class="yv-v" v="3"></span>Jesus said, <span class="wj">Follow me.</span> Then he left.</div></div>"""

        renderSheet(reference = testVerseReference, readerColorScheme = readerColorScheme)
        composeTestRule.waitUntil {
            composeTestRule.onAllNodesWithText("Jesus said", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun verseColors(text: String): Set<Color> {
        val layoutInput = textLayout("Jesus said", substring = true).layoutInput
        val start = layoutInput.text.text.indexOf(text)
        assertTrue(start >= 0, "\"$text\" is not in the verse")
        return (start until start + text.length)
            .map { offset ->
                layoutInput.text.spanStyles
                    .lastOrNull { it.start <= offset && offset < it.end && it.item.color.isSpecified }
                    ?.item
                    ?.color
                    ?: layoutInput.style.color
            }.toSet()
    }

    @Test
    fun `the verse paints the words of Christ in the light reader theme's red and the rest in its text color`() {
        renderVerseWithWordsOfChrist(PureWhite)

        assertEquals(setOf(Color(0xFF94000C)), verseColors("Follow me."))
        assertEquals(setOf(PureWhite.foreground), verseColors("Jesus said"))
        assertEquals(setOf(PureWhite.foreground), verseColors("Then he left."))
    }

    @Test
    fun `the verse paints the words of Christ in the dark reader theme's red and the rest in its text color`() {
        renderVerseWithWordsOfChrist(Charcoal)

        assertEquals(setOf(Color(0xFFE4BFC2)), verseColors("Follow me."))
        assertEquals(setOf(Charcoal.foreground), verseColors("Jesus said"))
        assertEquals(setOf(Charcoal.foreground), verseColors("Then he left."))
    }

    // ----- Text Direction

    @Test
    fun `footnote text direction follows the version`() {
        assertEquals(TextDirection.Rtl, footnoteTextDirection(isVersionRightToLeft = true))
        assertEquals(TextDirection.Ltr, footnoteTextDirection(isVersionRightToLeft = false))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `the sheet reads a right-to-left version's footnotes right to left`() {
        renderSheet(
            version = BibleVersion(id = 1, textDirection = "rtl"),
            reference = null,
            footnotes = listOf(AnnotatedString("Selah שלום")),
        )

        assertEquals(ResolvedTextDirection.Rtl, textLayout("Selah שלום").getParagraphDirection(0))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a right-to-left footnote reads right to left on a left-to-right device with its label on the left`() {
        renderFootnotes(listOf(AnnotatedString("Selah שלום")), isVersionRightToLeft = true)

        assertEquals(ResolvedTextDirection.Rtl, textLayout("Selah שלום").getParagraphDirection(0))
        val label = composeTestRule.onNodeWithText("a.").getBoundsInRoot()
        val body = composeTestRule.onNodeWithText("Selah שלום").getBoundsInRoot()
        assertTrue(label.left < body.left)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a left-to-right footnote reads left to right on a right-to-left device with its label on the right`() {
        renderFootnotes(
            listOf(AnnotatedString("שלום Selah")),
            isVersionRightToLeft = false,
            deviceDirection = LayoutDirection.Rtl,
        )

        assertEquals(ResolvedTextDirection.Ltr, textLayout("שלום Selah").getParagraphDirection(0))
        val label = composeTestRule.onNodeWithText("a.").getBoundsInRoot()
        val body = composeTestRule.onNodeWithText("שלום Selah").getBoundsInRoot()
        assertTrue(label.left > body.left)
    }
}
