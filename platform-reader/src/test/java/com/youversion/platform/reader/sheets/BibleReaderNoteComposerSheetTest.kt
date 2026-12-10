package com.youversion.platform.reader.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.reader.domain.NoteDraft
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(PlatformInternalApi::class)
@RunWith(RobolectricTestRunner::class)
class BibleReaderNoteComposerSheetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val savedNote =
        Note(
            id = "n1",
            title = null,
            content = "Loved the world",
            color = "ffec5b",
            references = listOf(BibleReference(111, "JHN", 3, 16, 17)),
            languageTag = null,
            tags = null,
            status = NoteStatus.PUBLIC,
            createdTime = null,
            updatedTime = null,
        )
    private val deletedNotes = mutableListOf<Note>()
    private var draft by mutableStateOf<NoteDraft?>(
        NoteDraft(
            listOf(BibleReference(111, "JHN", 3, 16)),
            emptySet(),
            "John 3:16",
            "user:a",
            savedNotes = listOf(savedNote),
        ),
    )

    private fun Note.withContent(content: String): Note =
        Note(id, title, content, color, references, languageTag, tags, status, createdTime, updatedTime)

    private fun SemanticsNodeInteraction.assertTextLayoutLineCount(expectedLineCount: Int) {
        assertEquals(expectedLineCount, textLayoutLineCount())
    }

    private fun SemanticsNodeInteraction.textLayoutLineCount(): Int = textLayoutResult().lineCount

    private fun SemanticsNodeInteraction.textLayoutResult(): TextLayoutResult {
        val layoutResults = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layoutResults)
        return layoutResults.single()
    }

    private fun sevenLineNoteText(): SemanticsNodeInteraction =
        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true)

    private fun renderSevenLineNoteText() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                SavedNoteText(text = (1..7).joinToString("\n") { "Line $it" }, isEnabled = true)
            }
        }
    }

    private fun <T> framesAfterTapping(
        buttonText: String,
        measure: () -> T,
    ): List<T> {
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithText(buttonText).performClick()
        val frames =
            List(60) {
                composeTestRule.mainClock.advanceTimeByFrame()
                composeTestRule.waitForIdle()
                measure()
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        return frames + measure()
    }

    private fun renderComposer() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                draft?.let { current ->
                    BibleReaderNoteComposerSheet(
                        draft = current,
                        noteReferenceTitle = { references -> if (references.size == 1) "John 3:16-17" else "?" },
                        onUpdate = { content, isPublic, hexColor ->
                            draft = current.edited(content, isPublic, hexColor)
                        },
                        onSave = {},
                        onEditSavedNote = { draft = current.editing(it) },
                        onDeleteSavedNote = { deletedNotes += it },
                        onDismissRequest = {
                            draft = if (current.hasChanges) current.copy(showsDiscardConfirmation = true) else null
                        },
                        onConfirmDiscard = { draft = null },
                        onCancelDiscard = { draft = current.copy(showsDiscardConfirmation = false) },
                        onDismissSaveError = {},
                    )
                }
            }
        }
    }

    @Test
    fun `swiping away an edited note asks to discard and keeps the composer`() {
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born again")

        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_content_field").assertIsDisplayed()
        assertEquals("Born again", assertNotNull(draft).content)
    }

    @Test
    fun `cancelling discard leaves the composer editable`() {
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born")
        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Discard"))).performClick()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput(" again")

        composeTestRule.onNodeWithText("Discard note?").assertDoesNotExist()
        assertEquals("Born again", assertNotNull(draft).content)
    }

    @Test
    fun `the visibility control is a switch with a full-size touch target`() {
        renderComposer()
        val toggle = composeTestRule.onNodeWithTag("note_visibility_toggle")

        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOff()
        val touchBounds = toggle.fetchSemanticsNode().touchBoundsInRoot
        val minimumTouchPx = with(composeTestRule.density) { 48.dp.toPx() }
        assertTrue(touchBounds.height >= minimumTouchPx - 1f, "touch height ${touchBounds.height}")
        toggle.performClick()

        toggle.assertIsOn()
        assertTrue(assertNotNull(draft).isPublic)
    }

    @Test
    fun `the text field keeps its label after the reader types`() {
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born again")

        composeTestRule.onNodeWithContentDescription("Add Note…").assertIsDisplayed()
    }

    @Test
    fun `color swatches announce their color and selection rather than a highlight`() {
        renderComposer()
        composeTestRule.onNodeWithContentDescription("green").performClick()

        composeTestRule.onNodeWithContentDescription("green").assertIsSelected()
        composeTestRule.onNodeWithContentDescription("Add green highlight").assertDoesNotExist()
        assertEquals("b4ffc1", assertNotNull(draft).hexColor)
    }

    @Test
    fun `swiping away an unedited note closes it`() {
        renderComposer()

        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        assertNull(draft)
    }

    @Test
    fun `tapping a saved note over unsaved text asks before replacing it`() {
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Unsaved")

        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.onNodeWithText("Replace unsaved changes?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Replace").performClick()

        val edited = assertNotNull(draft)
        assertEquals(savedNote, edited.editingNote)
        assertEquals("Loved the world", edited.content)
        composeTestRule.onNodeWithText("John 3:16-17").assertIsDisplayed()
    }

    @Test
    fun `an edited note whose passage cannot be read keeps the selection's title`() {
        draft =
            draft?.editing(
                Note(
                    id = "n2",
                    title = null,
                    content = "Unreadable passage",
                    color = null,
                    references = null,
                    languageTag = null,
                    tags = null,
                    status = NoteStatus.PRIVATE,
                    createdTime = null,
                    updatedTime = null,
                ),
            )
        renderComposer()

        composeTestRule.onNodeWithText("John 3:16").assertIsDisplayed()
    }

    @Test
    fun `Save waits for a change to the edited note`() {
        renderComposer()
        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.onNodeWithTag("note_save_button").assertIsNotEnabled()

        composeTestRule.onNodeWithContentDescription("green").performClick()

        composeTestRule.onNodeWithTag("note_save_button").assertIsEnabled()
        composeTestRule.onNodeWithContentDescription("yellow").performClick()
        composeTestRule.onNodeWithTag("note_save_button").assertIsNotEnabled()
    }

    @Test
    fun `swiping a saved note deletes it only once the reader confirms`() {
        renderComposer()

        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithText("Delete saved note?").assertIsDisplayed()
        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Delete"))).performClick()
        assertTrue(deletedNotes.isEmpty())
        composeTestRule.onNodeWithTag("saved_note_card").assertIsDisplayed()

        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }
        composeTestRule.onNode(hasText("Delete") and hasAnySibling(hasText("Cancel"))).performClick()

        assertEquals(listOf(savedNote), deletedNotes)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a saved note longer than six lines expands and collapses without opening the editor`() {
        draft = draft?.copy(savedNotes = listOf(savedNote.withContent((1..7).joinToString("\n") { "Line $it" })))
        renderComposer()
        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(6)
        val moreButton = composeTestRule.onNodeWithText("More").performScrollTo()
        moreButton.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val buttonSize = moreButton.fetchSemanticsNode().size
        val minimumTouchPx = with(composeTestRule.density) { 48.dp.roundToPx() }
        assertTrue(buttonSize.width >= minimumTouchPx, "button width ${buttonSize.width}")
        assertTrue(buttonSize.height >= minimumTouchPx, "button height ${buttonSize.height}")

        moreButton.performClick()
        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(7)
        composeTestRule.onNodeWithText("More").assertDoesNotExist()

        composeTestRule.onNodeWithText("Less").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(6)
        composeTestRule.onNodeWithText("More").assertIsDisplayed()
        assertNull(assertNotNull(draft).editingNote)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an expanded saved note keeps its Less button after recreation`() {
        val restorationTester = StateRestorationTester(composeTestRule)
        restorationTester.setContent {
            BibleReaderMaterialTheme {
                SavedNoteText(text = (1..7).joinToString("\n") { "Line $it" }, isEnabled = true)
            }
        }
        composeTestRule.onNodeWithText("More").performClick()

        restorationTester.emulateSavedInstanceStateRestore()

        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(7)
        composeTestRule.onNodeWithText("Less").performClick()
        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(6)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `More grows the note gradually rather than in one frame`() {
        renderSevenLineNoteText()
        val collapsedHeight = sevenLineNoteText().fetchSemanticsNode().boundsInRoot.height

        val heights = framesAfterTapping("More") { sevenLineNoteText().fetchSemanticsNode().boundsInRoot.height }
        val expandedHeight = heights.last()

        assertTrue(heights.any { it > collapsedHeight && it < expandedHeight }, "$collapsedHeight $heights")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `Less shrinks the whole note gradually and ellipsizes it once collapsed`() {
        renderSevenLineNoteText()
        composeTestRule.onNodeWithText("More").performClick()
        val expandedHeight = sevenLineNoteText().fetchSemanticsNode().boundsInRoot.height

        val frames =
            framesAfterTapping("Less") {
                sevenLineNoteText().fetchSemanticsNode().boundsInRoot.height to
                    sevenLineNoteText().textLayoutLineCount()
            }
        val (collapsedHeight, collapsedLineCount) = frames.last()
        val shrinkingFrames = frames.filter { (height, _) -> height > collapsedHeight && height < expandedHeight }

        assertTrue(shrinkingFrames.isNotEmpty(), "$expandedHeight $frames")
        assertTrue(shrinkingFrames.all { (_, lineCount) -> lineCount == 7 }, "$frames")
        assertEquals(6, collapsedLineCount)
        assertTrue(sevenLineNoteText().textLayoutResult().isLineEllipsized(5))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `More tapped twice before the note redraws leaves it collapsed with an ellipsis`() {
        renderSevenLineNoteText()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.onNodeWithText("More").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("More").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        sevenLineNoteText().assertTextLayoutLineCount(6)
        assertTrue(sevenLineNoteText().textLayoutResult().isLineEllipsized(5))
        composeTestRule.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an expanded note that widens to fit six lines collapses and clamps again when narrowed`() {
        var noteWidth by mutableStateOf(120.dp)
        val text = (1..30).joinToString(" ") { "word$it" }
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(Modifier.requiredWidth(noteWidth)) { SavedNoteText(text = text, isEnabled = true) }
            }
        }
        composeTestRule.onNodeWithText("More").performClick()

        noteWidth = 1000.dp
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
        composeTestRule.onNodeWithText("More").assertDoesNotExist()

        noteWidth = 120.dp
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("word30", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(6)
        composeTestRule.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `More is disabled while a save is in flight`() {
        draft =
            draft?.copy(
                savedNotes = listOf(savedNote.withContent((1..7).joinToString("\n") { "Line $it" })),
                isSaving = true,
            )
        renderComposer()

        composeTestRule.onNodeWithText("More").performScrollTo().assertIsNotEnabled()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `More fades while the note is disabled`() {
        var isEnabled by mutableStateOf(true)
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                SavedNoteText(text = (1..7).joinToString("\n") { "Line $it" }, isEnabled = isEnabled)
            }
        }
        val moreLabel = composeTestRule.onNodeWithText("More", useUnmergedTree = true)
        assertEquals(
            1f,
            moreLabel
                .textLayoutResult()
                .layoutInput.style.color.alpha,
            absoluteTolerance = 0.01f,
        )

        isEnabled = false
        composeTestRule.waitForIdle()

        assertEquals(
            0.5f,
            moreLabel
                .textLayoutResult()
                .layoutInput.style.color.alpha,
            absoluteTolerance = 0.01f,
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a saved note of exactly six lines shows no More button`() {
        draft = draft?.copy(savedNotes = listOf(savedNote.withContent((1..6).joinToString("\n") { "Line $it" })))
        renderComposer()

        composeTestRule.onNodeWithText("Line 6", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(6)
        composeTestRule.onNodeWithText("More").assertDoesNotExist()
        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
    }

    @Test
    fun `a saved note offers delete as an accessibility action`() {
        renderComposer()
        val card = composeTestRule.onNodeWithTag("saved_note_card")

        val action = card.fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Delete", action.label)
        composeTestRule.runOnUiThread { action.action() }

        composeTestRule.onNodeWithText("Delete saved note?").assertIsDisplayed()
    }
}
