package com.youversion.platform.reader.sheets

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.youversion.platform.reader.BibleReaderVerseAction
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.Charcoal
import com.youversion.platform.ui.theme.PureWhite
import com.youversion.platform.ui.theme.TrueBlack
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.youversion.platform.ui.R as UiR

@RunWith(RobolectricTestRunner::class)
class BibleReaderVerseActionSheetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val spokenColorNames =
        mapOf(
            HighlightColor.Yellow to "yellow",
            HighlightColor.Green to "green",
            HighlightColor.Blue to "blue",
            HighlightColor.Orange to "orange",
            HighlightColor.Pink to "pink",
            HighlightColor.Purple to "purple",
        )

    private fun renderSheet(
        actions: List<BibleReaderVerseAction> = BibleReaderVerseAction.defaults,
        onCustomAction: (BibleReaderVerseAction) -> Unit = {},
        highlightSwatches: List<HighlightSwatch> = emptyList(),
        showsHighlightColors: Boolean = true,
        onAddHighlight: (String) -> Unit = {},
        onRemoveHighlight: (String) -> Unit = {},
        onSave: () -> Unit = {},
        onCopy: () -> Unit = {},
        onShare: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                BibleReaderVerseActionSheet(
                    actions = actions,
                    highlightSwatches = highlightSwatches,
                    showsHighlightColors = showsHighlightColors,
                    onAddHighlight = onAddHighlight,
                    onRemoveHighlight = onRemoveHighlight,
                    onSave = onSave,
                    onCopy = onCopy,
                    onShare = onShare,
                    onCustomAction = onCustomAction,
                )
            }
        }
    }

    @Test
    fun `hides the highlight colors when sign-in is unavailable`() {
        renderSheet(
            highlightSwatches =
                listOf(
                    HighlightSwatch(HighlightColor.Yellow.hexColor, HighlightColor.Yellow, true),
                    HighlightSwatch(HighlightColor.Green.hexColor, HighlightColor.Green, false),
                ),
            showsHighlightColors = false,
        )

        composeTestRule.onNodeWithContentDescription("Remove yellow highlight").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Add green highlight").assertDoesNotExist()
    }

    @Test
    fun `keeps copy and share available when the highlight colors are hidden`() {
        renderSheet(
            highlightSwatches = listOf(HighlightSwatch(HighlightColor.Green.hexColor, HighlightColor.Green, false)),
            showsHighlightColors = false,
        )

        composeTestRule.onNodeWithContentDescription("Copy").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Share").assertIsDisplayed()
    }

    // ----- Action Buttons

    @Test
    fun `displays Copy button`() {
        renderSheet()

        composeTestRule.onNodeWithText("Copy").assertIsDisplayed()
    }

    @Test
    fun `displays Share button`() {
        renderSheet()

        composeTestRule.onNodeWithText("Share").assertIsDisplayed()
    }

    @Test
    fun `clicking Copy button calls onCopy`() {
        var isCopied = false

        renderSheet(onCopy = { isCopied = true })

        composeTestRule.onNodeWithText("Copy").performClick()

        assertTrue(isCopied)
    }

    @Test
    fun `clicking Share button calls onShare`() {
        var isShared = false

        renderSheet(onShare = { isShared = true })

        composeTestRule.onNodeWithText("Share").performClick()

        assertTrue(isShared)
    }

    @Test
    fun `Copy button has correct content description`() {
        renderSheet()

        composeTestRule.onNodeWithContentDescription("Copy").assertIsDisplayed()
    }

    @Test
    fun `Share button has correct content description`() {
        renderSheet()

        composeTestRule.onNodeWithContentDescription("Share").assertIsDisplayed()
    }

    // ----- Configured Actions

    private val bookmark =
        BibleReaderVerseAction(id = "bookmark", label = "Bookmark", icon = Icons.Filled.Star, onClick = {})

    @Test
    fun `shows the configured actions in their order`() {
        renderSheet(actions = listOf(BibleReaderVerseAction.Share, bookmark, BibleReaderVerseAction.Copy))

        val share = composeTestRule.onNodeWithText("Share").getBoundsInRoot().left
        val custom = composeTestRule.onNodeWithText("Bookmark").getBoundsInRoot().left
        val copy = composeTestRule.onNodeWithText("Copy").getBoundsInRoot().left
        assertTrue(share < custom && custom < copy)
    }

    @Test
    fun `leaves out the built-in actions the list omits`() {
        renderSheet(
            actions = listOf(BibleReaderVerseAction.Copy),
            highlightSwatches = listOf(HighlightSwatch(HighlightColor.Green.hexColor, HighlightColor.Green, false)),
        )

        composeTestRule.onNodeWithText("Copy").assertIsDisplayed()
        composeTestRule.onNodeWithText("Share").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Add green highlight").assertDoesNotExist()
    }

    @Test
    fun `clicking a custom action hands that action to onCustomAction`() {
        var clicked: BibleReaderVerseAction? = null

        renderSheet(actions = BibleReaderVerseAction.defaults + bookmark, onCustomAction = { clicked = it })
        composeTestRule.onNodeWithText("Bookmark").performClick()

        assertEquals(bookmark, clicked)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34])
    fun `a custom action's label fits on one line inside its button`() {
        renderSheet(actions = listOf(BibleReaderVerseAction("long", "Remember this", Icons.Filled.Star) {}))

        val layoutResults = mutableListOf<TextLayoutResult>()
        val label = composeTestRule.onNodeWithText("Remember this", useUnmergedTree = true)
        label
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layoutResults)
        val labelBounds = label.getBoundsInRoot()
        val buttonBounds = composeTestRule.onNodeWithText("Remember this").getBoundsInRoot()

        assertEquals(1, layoutResults.single().lineCount)
        assertTrue(labelBounds.left >= buttonBounds.left && labelBounds.right <= buttonBounds.right)
    }

    // ----- Highlight Color Picker

    @Test
    fun `displays an add affordance for a color to add`() {
        renderSheet(
            highlightSwatches = listOf(HighlightSwatch(HighlightColor.Yellow.hexColor, HighlightColor.Yellow, false)),
        )

        composeTestRule.onNodeWithContentDescription("Add yellow highlight").assertIsDisplayed()
    }

    @Test
    fun `displays a remove affordance for a color to remove`() {
        renderSheet(
            highlightSwatches = listOf(HighlightSwatch(HighlightColor.Yellow.hexColor, HighlightColor.Yellow, true)),
        )

        composeTestRule.onNodeWithContentDescription("Remove yellow highlight").assertIsDisplayed()
    }

    @Test
    fun `every palette color announces an add highlight label`() {
        renderSheet(
            highlightSwatches = HighlightColor.entries.map { HighlightSwatch(it.hexColor, it, false) },
        )

        spokenColorNames.values.forEach { name ->
            composeTestRule.onNodeWithContentDescription("Add $name highlight").assertExists()
        }
    }

    @Test
    fun `every palette color announces a remove highlight label`() {
        renderSheet(
            highlightSwatches = HighlightColor.entries.map { HighlightSwatch(it.hexColor, it, true) },
        )

        spokenColorNames.values.forEach { name ->
            composeTestRule.onNodeWithContentDescription("Remove $name highlight").assertExists()
        }
    }

    @Test
    fun `clicking a color to add calls onAddHighlight with its hex`() {
        var addedHex: String? = null

        renderSheet(
            highlightSwatches = listOf(HighlightSwatch(HighlightColor.Green.hexColor, HighlightColor.Green, false)),
            onAddHighlight = { addedHex = it },
        )

        composeTestRule.onNodeWithContentDescription("Add green highlight").performClick()

        assertEquals(HighlightColor.Green.hexColor, addedHex)
    }

    @Test
    fun `clicking a color to remove calls onRemoveHighlight with its hex`() {
        var removedHex: String? = null

        renderSheet(
            highlightSwatches = listOf(HighlightSwatch(HighlightColor.Blue.hexColor, HighlightColor.Blue, true)),
            onRemoveHighlight = { removedHex = it },
        )

        composeTestRule.onNodeWithContentDescription("Remove blue highlight").performClick()

        assertEquals(HighlightColor.Blue.hexColor, removedHex)
    }

    @Test
    fun `a color outside the palette is spoken as its hex and removes its saved value`() {
        var removedHex: String? = null

        renderSheet(
            highlightSwatches = listOf(HighlightSwatch("a1b2c3", null, true)),
            onRemoveHighlight = { removedHex = it },
        )
        composeTestRule.onNodeWithContentDescription("Remove #A1B2C3 highlight").performClick()

        assertEquals("a1b2c3", removedHex)
    }

    // ----- Swatch Color

    @Test
    fun `swatchColor keeps the palette color on a light theme`() {
        assertEquals(HighlightColor.Yellow.color, HighlightColor.Yellow.swatchColor(PureWhite))
    }

    @Test
    fun `swatchColor mixes the palette color into the reader background on a dark theme`() {
        val swatchColor = HighlightColor.Yellow.swatchColor(Charcoal)

        assertEquals(1f, swatchColor.alpha)
        assertEquals((255f * 0.2f + 43f * 0.8f) / 255f, swatchColor.red, absoluteTolerance = 0.005f)
        assertEquals((236f * 0.2f + 48f * 0.8f) / 255f, swatchColor.green, absoluteTolerance = 0.005f)
        assertEquals((91f * 0.2f + 49f * 0.8f) / 255f, swatchColor.blue, absoluteTolerance = 0.005f)
    }

    @Test
    fun `swatchColor lets more of the palette color through on the black theme`() {
        val swatchColor = HighlightColor.Yellow.swatchColor(TrueBlack)

        assertEquals((255f * 0.25f + 18f * 0.75f) / 255f, swatchColor.red, absoluteTolerance = 0.005f)
        assertEquals((236f * 0.25f + 18f * 0.75f) / 255f, swatchColor.green, absoluteTolerance = 0.005f)
        assertEquals((91f * 0.25f + 18f * 0.75f) / 255f, swatchColor.blue, absoluteTolerance = 0.005f)
    }

    // ----- Palette

    @Test
    fun `the palette offers the six default highlight colors`() {
        assertEquals(
            listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"),
            HighlightColor.entries.map { it.hexColor },
        )
    }

    @Test
    fun `each palette entry is named by the shared highlight color label`() {
        assertEquals(
            listOf(
                UiR.string.highlight_yellow,
                UiR.string.highlight_green,
                UiR.string.highlight_blue,
                UiR.string.highlight_orange,
                UiR.string.highlight_pink,
                UiR.string.highlight_purple,
            ),
            HighlightColor.entries.map { it.nameResId },
        )
        assertEquals(HighlightColor.entries, spokenColorNames.keys.toList())
    }

    @Test
    fun `each palette entry renders the color it stores`() {
        HighlightColor.entries.forEach { highlightColor ->
            assertEquals(
                Color(0xFF000000L or highlightColor.hexColor.toLong(radix = 16)),
                highlightColor.color,
            )
        }
    }
}
