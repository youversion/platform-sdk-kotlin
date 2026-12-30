package com.youversion.platform.reader.sheets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentDialog
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.NativeKeyEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.reader.domain.NoteDismissal
import com.youversion.platform.reader.domain.NoteDraft
import com.youversion.platform.reader.domain.NoteQuestion
import com.youversion.platform.reader.domain.NoteView
import com.youversion.platform.reader.domain.NoteViewKey
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import io.mockk.every
import io.mockk.spyk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SAVED_STATE_HOST_ID = 4242
private const val LONG_NOTE_LINE_COUNT = 30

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
    private var backRequests = 0
    private var dismissalRequests = 0
    private val contentFromClosedViews = mutableListOf<String>()
    private val changedViewKeys = mutableListOf<NoteViewKey>()
    private var saveNote: () -> Unit = {}
    private var requestDismissal: () -> Unit = ::askToDiscardOrClose
    private var noteReferenceTitle: (List<BibleReference>) -> String = { references ->
        if (references.size == 1) "John 3:16-17" else "?"
    }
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

    private fun fieldFontSize(): TextUnit =
        composeTestRule
            .onNodeWithTag("note_content_field")
            .textLayoutResult()
            .layoutInput.style.fontSize

    private fun cardLeft(): Float =
        composeTestRule
            .onNodeWithTag("saved_note_card")
            .fetchSemanticsNode()
            .positionInRoot.x

    private fun swipeActionWidthPx(): Float = with(composeTestRule.density) { SWIPE_ACTION_WIDTH.dp.toPx() }

    private fun dp(value: Float): Float = with(composeTestRule.density) { value.dp.toPx() }

    private fun sheetBitmap(): Bitmap {
        val view = assertNotNull(ShadowDialog.getLatestDialog().window).decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        composeTestRule.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    private fun Bitmap.darkestShadeIn(bounds: Rect): Float {
        val left = bounds.left.toInt().coerceIn(0, width)
        val right = bounds.right.toInt().coerceIn(0, width)
        val top = bounds.top.toInt().coerceIn(0, height)
        val bottom = bounds.bottom.toInt().coerceIn(0, height)
        var darkest = 1f
        for (x in left until right) {
            for (y in top until bottom) {
                val pixel = getPixel(x, y)
                darkest = minOf(darkest, (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / (3f * 255f))
            }
        }
        return darkest
    }

    private fun titleBounds(): Rect =
        composeTestRule
            .onNodeWithTag("saved_note_title", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInWindow

    private fun advanceFrames(count: Int) {
        repeat(count) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }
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

    private fun renderComposer(hasSavedNoteActions: Boolean = true) {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                draft?.let { current -> SheetUnderTest(current, hasSavedNoteActions) }
            }
        }
    }

    private fun updateDraft(change: (NoteDraft) -> NoteDraft) {
        draft = draft?.let { live -> if (live.isBusy) live else change(live) }
    }

    private fun askToDiscardOrClose() {
        draft =
            draft?.let { live ->
                live
                    .copy(
                        pendingQuestion = NoteQuestion.Discard(NoteDismissal.CLOSE),
                    ).takeIf { live.hasChanges }
            }
    }

    @Composable
    private fun SheetUnderTest(
        current: NoteDraft,
        hasSavedNoteActions: Boolean,
    ) {
        BibleReaderNoteComposerSheet(
            draft = current,
            hasSavedNoteActions = hasSavedNoteActions,
            noteReferenceTitle = noteReferenceTitle,
            onContentChange = { viewKey, content ->
                changedViewKeys += viewKey
                if (viewKey != draft?.viewKey) contentFromClosedViews += content
                updateDraft { it.edited(content = content) }
            },
            onVisibilityChange = { viewKey, isPublic ->
                changedViewKeys += viewKey
                updateDraft { it.edited(isPublic = isPublic) }
            },
            onColorChange = { viewKey, hexColor ->
                changedViewKeys += viewKey
                updateDraft { it.edited(hexColor = hexColor) }
            },
            onSave = { saveNote() },
            onEditSavedNote = { viewKey, content, note ->
                updateDraft { live ->
                    if (live.viewKey == viewKey) live.edited(content = content).openingSavedNote(note) else live
                }
            },
            onConfirmReplace = { updateDraft(NoteDraft::replacingWithPendingEditNote) },
            onCancelReplace = { updateDraft(NoteDraft::cancellingReplace) },
            onDeleteSavedNote = { deletedNotes += it },
            onBack = {
                draft =
                    draft?.let { live ->
                        if (live.hasChanges) {
                            live.copy(pendingQuestion = NoteQuestion.Discard(NoteDismissal.BACK))
                        } else {
                            live.leavingEdit()
                        }
                    }
                backRequests++
            },
            onDismissRequest = {
                dismissalRequests++
                requestDismissal()
            },
            onConfirmDiscard = {
                draft =
                    draft?.let { live ->
                        when ((live.pendingQuestion as? NoteQuestion.Discard)?.dismissal) {
                            NoteDismissal.CLOSE -> null
                            NoteDismissal.BACK -> live.leavingEdit()
                            null -> live
                        }
                    }
            },
            onCancelDiscard = { draft = draft?.cancellingDiscard() },
            onDismissSaveError = {},
        )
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
    fun `an unedited note closed by a host that collects its state never shows its sheet again`() {
        val drafts = MutableStateFlow(draft)
        requestDismissal = { drafts.value = null }
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                drafts.collectAsState().value?.let { current -> SheetUnderTest(current, hasSavedNoteActions = true) }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        pressDialogBack()
        val shownFrames =
            List(60) {
                advanceFrames(1)
                composeTestRule
                    .onAllNodesWithTag("note_content_field")
                    .fetchSemanticsNodes()
                    .any { !it.boundsInWindow.isEmpty }
            }
        composeTestRule.mainClock.autoAdvance = true

        assertNull(drafts.value)
        assertEquals(shownFrames.sortedDescending(), shownFrames)
        assertTrue(shownFrames.first())
        composeTestRule.onNodeWithTag("note_composer_sheet").assertDoesNotExist()
    }

    @Test
    fun `tapping a saved note over unsaved changes asks before replacing them`() {
        renderComposer()
        composeTestRule.onNodeWithContentDescription("green").performClick()

        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.onNodeWithText("Replace unsaved changes?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Replace").performClick()

        val edited = assertNotNull(draft)
        assertEquals(savedNote, edited.editingNote)
        assertEquals("Loved the world", edited.content)
        composeTestRule.onNodeWithText("John 3:16-17").assertIsDisplayed()
    }

    private fun manySavedNotes(): List<Note> =
        (1..8).map { number ->
            Note(
                "n$number",
                null,
                "Note $number" + (2..6).joinToString("") { "\nLine $it" },
                null,
                savedNote.references,
                null,
                null,
                NoteStatus.PRIVATE,
                null,
                null,
            )
        }

    private fun lastSavedNote(): SemanticsNodeInteraction = composeTestRule.onNodeWithText("Note 8", substring = true)

    private fun top(node: SemanticsNodeInteraction): Float = node.fetchSemanticsNode().positionInRoot.y

    private fun assertCancelKeepsScrolledPlace() {
        renderComposer()
        composeTestRule.onAllNodesWithTag("saved_note_card")[0].performScrollTo().performClick()
        val editFieldTop = top(composeTestRule.onNodeWithTag("note_content_field"))
        shownCancelButton().performClick()
        composeTestRule.waitForIdle()
        lastSavedNote().assertIsNotDisplayed().performScrollTo()
        val openedTop = top(lastSavedNote())

        lastSavedNote().performClick()
        composeTestRule.waitForIdle()
        assertEquals(editFieldTop, top(composeTestRule.onNodeWithTag("note_content_field")), absoluteTolerance = 1f)
        shownCancelButton().performClick()
        composeTestRule.waitForIdle()

        lastSavedNote().assertIsDisplayed()
        assertEquals(openedTop, top(lastSavedNote()), absoluteTolerance = 1f)
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit returns the list to where its note was, and the edit opens at the top`() {
        draft = draft?.copy(savedNotes = manySavedNotes(), isSavedNotesOnly = true)

        assertCancelKeepsScrolledPlace()
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit returns the composer to where its note was, and the edit opens at the top`() {
        draft = draft?.copy(savedNotes = manySavedNotes())

        assertCancelKeepsScrolledPlace()
    }

    private fun scrollRangeAround(tag: String): ScrollAxisRange =
        composeTestRule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                    hasAnyDescendant(hasTestTag(tag)),
            ).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]

    private fun composerScrollRange(): ScrollAxisRange = scrollRangeAround("note_content_field")

    private fun savedNotesBelowLongNote(): List<Note> =
        manySavedNotes().mapIndexed { index, note ->
            if (index == 0) note.withContent((1..LONG_NOTE_LINE_COUNT).joinToString("\n") { "Long $it" }) else note
        }

    private fun longNoteText(): SemanticsNodeInteraction =
        composeTestRule.onNodeWithText("Long 1\n", substring = true, useUnmergedTree = true)

    private fun expandLongNote() {
        composeTestRule.onNodeWithText("More").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        longNoteText().assertTextLayoutLineCount(LONG_NOTE_LINE_COUNT)
    }

    private fun assertCancelKeepsPlaceBelowExpandedNote(whileEditing: () -> Unit = {}) {
        val tappedNote = composeTestRule.onNodeWithText("Note 4", substring = true)
        expandLongNote()
        tappedNote.performScrollTo()
        val openedTop = top(tappedNote)
        val openedScroll = scrollRangeAround("saved_note_card").value()
        tappedNote.performClick()
        composeTestRule.waitForIdle()
        whileEditing()

        shownCancelButton().performClick()
        composeTestRule.waitForIdle()

        tappedNote.assertIsDisplayed()
        assertEquals(openedTop, top(tappedNote), absoluteTolerance = 1f)
        assertEquals(openedScroll, scrollRangeAround("saved_note_card").value())
        longNoteText().assertTextLayoutLineCount(LONG_NOTE_LINE_COUNT)
        composeTestRule.onNodeWithText("Less").assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit returns the list to its note below one still expanded`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote(), isSavedNotesOnly = true)
        renderComposer()

        assertCancelKeepsPlaceBelowExpandedNote()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit returns the composer to its note below one still expanded`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote())
        renderComposer()

        assertCancelKeepsPlaceBelowExpandedNote()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a saved note collapsed again with Less stays collapsed after Cancel in an edit`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote(), isSavedNotesOnly = true)
        renderComposer()
        expandLongNote()
        composeTestRule.onNodeWithText("Less").performScrollTo().performClick()

        composeTestRule.onAllNodesWithTag("saved_note_card")[1].performScrollTo().performClick()
        shownCancelButton().performClick()

        longNoteText().assertTextLayoutLineCount(6)
        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an expanded saved note is still expanded once the reader clears the composer's text`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote())
        renderComposer()
        expandLongNote()

        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Typed")
        longNoteText().assertDoesNotExist()
        composeTestRule.onNodeWithTag("note_content_field").performTextClearance()

        longNoteText().assertTextLayoutLineCount(LONG_NOTE_LINE_COUNT)
        composeTestRule.onNodeWithText("Less").assertExists()
    }

    private fun manyLongSavedNotes(): List<Note> = manySavedNotes().map { it.withContent(it.content + "\nLine 7") }

    private fun scrollToBottom() {
        composeTestRule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                    hasAnyDescendant(hasTestTag("saved_note_card")),
            ).performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> scrollBy(0f, 100_000f) }
        composeTestRule.waitForIdle()
        val range = scrollRangeAround("saved_note_card")
        assertTrue(range.maxValue() > 0f, "the notes do not scroll on this screen")
        assertEquals(range.maxValue(), range.value())
    }

    /**
     * Scrolls the saved notes to the very bottom, hides them with [leave], and asserts that once [comeBack] shows them
     * again they are scrolled as they were from the first frame they exist, and settle where they were on screen.
     */
    private fun assertBottomKept(
        leave: () -> Unit,
        comeBack: () -> Unit,
    ) {
        scrollToBottom()
        val openedTop = top(lastSavedNote())
        val openedScroll = scrollRangeAround("saved_note_card").value()
        leave()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()

        composeTestRule.mainClock.autoAdvance = false
        comeBack()
        advanceFramesUntil("showed its notes") {
            composeTestRule.onAllNodesWithTag("saved_note_card").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) { frame ->
            assertEquals(openedScroll, scrollRangeAround("saved_note_card").value(), "frame $frame")
            advanceFrames(1)
        }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(openedScroll, scrollRangeAround("saved_note_card").value())
        assertEquals(openedTop, top(lastSavedNote()), absoluteTolerance = 1f)
    }

    private fun assertCancelKeepsBottom() {
        renderComposer()
        assertBottomKept(leave = { lastSavedNote().performClick() }, comeBack = { shownCancelButton().performClick() })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit returns the list of long collapsed notes to its very bottom`() {
        draft = draft?.copy(savedNotes = manyLongSavedNotes(), isSavedNotesOnly = true)

        assertCancelKeepsBottom()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit returns the composer with long collapsed notes to its very bottom`() {
        draft = draft?.copy(savedNotes = manyLongSavedNotes())

        assertCancelKeepsBottom()
    }

    @Test
    fun `a saved note's text can be laid out without a width limit`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    SavedNoteText(text = (1..7).joinToString("\n") { "Line $it" }, isEnabled = true)
                }
            }
        }

        sevenLineNoteText().assertIsDisplayed()
        composeTestRule.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    fun `a saved note's short text can be laid out without a width limit`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    SavedNoteText(text = "Line 1", isEnabled = true)
                }
            }
        }

        composeTestRule.onNodeWithText("Line 1").assertIsDisplayed()
        composeTestRule.onNodeWithText("More").assertDoesNotExist()
    }

    @Test
    fun `a saved note's text stays at the top of a space taller than it needs`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(modifier = Modifier.size(300.dp), propagateMinConstraints = true) {
                    SavedNoteText(text = "Line 1", isEnabled = true)
                }
            }
        }

        composeTestRule.onNodeWithText("Line 1").assertTopPositionInRootIsEqualTo(16.dp)
    }

    private fun editLastNoteKeepingText(): Note {
        renderComposer()
        lastSavedNote().performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("note_content_field").performTextClearance()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput((1..6).joinToString("\n") { "Kept $it" })
        composeTestRule.waitForIdle()
        return assertNotNull(assertNotNull(draft).editingNote)
    }

    private fun assertComposerOpensAtTop() {
        composeTestRule.waitForIdle()
        val composer = assertNotNull(draft)
        assertEquals(NoteView.COMPOSER, composer.view)
        assertTrue(composer.content.startsWith("Kept 1"))
        val range = composerScrollRange()
        assertTrue(range.maxValue() > 0f, "the composer does not scroll on this screen")
        assertEquals(0f, range.value())
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun `an edit from the list to a note deleted elsewhere becomes a composer opened at the top`() {
        draft =
            draft?.copy(
                references = savedNote.references.orEmpty(),
                savedNotes = manySavedNotes(),
                isSavedNotesOnly = true,
            )
        val edited = editLastNoteKeepingText()

        draft = draft?.forgetting(edited)?.listingSavedNotesOnPassage(edited.references.orEmpty(), "John 3:16-17")

        assertComposerOpensAtTop()
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun `an edit from the composer to a note deleted elsewhere becomes a composer opened at the top`() {
        draft = draft?.copy(references = savedNote.references.orEmpty(), savedNotes = manySavedNotes())
        val edited = editLastNoteKeepingText()

        draft = draft?.forgetting(edited)?.listingSavedNotesOnPassage(edited.references.orEmpty(), "John 3:16-17")

        assertComposerOpensAtTop()
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun `scrolling the list closes a saved note swiped open`() {
        draft = draft?.copy(savedNotes = manySavedNotes(), isSavedNotesOnly = true)
        renderComposer()
        val cards = { composeTestRule.onAllNodesWithTag("saved_note_card") }
        val restingLeft = cards()[0].fetchSemanticsNode().positionInRoot.x
        val restingTop = top(cards()[0])
        cards()[0].performTouchInput { swipeLeft() }
        assertEquals(
            restingLeft - swipeActionWidthPx(),
            cards()[0].fetchSemanticsNode().positionInRoot.x,
            absoluteTolerance = 1f,
        )

        cards()[0].performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()

        assertTrue(top(cards()[0]) < restingTop - 1f, "the list scrolled: $restingTop ${top(cards()[0])}")
        assertEquals(restingLeft, cards()[0].fetchSemanticsNode().positionInRoot.x, absoluteTolerance = 1f)
    }

    @Test
    fun `cancelling the replace question keeps the unsaved changes`() {
        renderComposer()
        composeTestRule.onNodeWithContentDescription("green").performClick()
        composeTestRule.onNodeWithTag("saved_note_card").performClick()

        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Replace"))).performClick()

        composeTestRule.onNodeWithText("Replace unsaved changes?").assertDoesNotExist()
        val kept = assertNotNull(draft)
        assertNull(kept.editingNote)
        assertEquals("b4ffc1", kept.hexColor)
    }

    @Test
    fun `the replace question goes away once its note is no longer listed`() {
        renderComposer()
        composeTestRule.onNodeWithContentDescription("green").performClick()
        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.onNodeWithText("Replace unsaved changes?").assertIsDisplayed()

        draft = draft?.listing(emptyList())
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Replace unsaved changes?").assertDoesNotExist()
    }

    @Test
    fun `tapping a saved note right after a redo, before the sheet redraws, asks before replacing the text`() {
        renderComposer()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("Born again")
        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()
        val openCard = clickAction("saved_note_card")

        pressKeyThen(redoKey()) { openCard() }

        val asked = assertNotNull(draft)
        assertNull(asked.editingNote)
        assertEquals("Born again", asked.content)
        composeTestRule.onNodeWithText("Replace unsaved changes?").assertIsDisplayed()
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
    fun `swiping a saved note reveals Delete, which deletes it only once the reader confirms`() {
        renderComposer()
        val restingLeft = cardLeft()

        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()
        assertEquals(restingLeft - swipeActionWidthPx(), cardLeft(), absoluteTolerance = 1f)
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        composeTestRule.onNodeWithText("Delete saved note?").assertIsDisplayed()
        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Delete"))).performClick()
        assertTrue(deletedNotes.isEmpty())
        assertEquals(restingLeft, cardLeft(), absoluteTolerance = 1f)

        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        composeTestRule.onNode(hasText("Delete") and hasAnySibling(hasText("Cancel"))).performClick()

        assertEquals(listOf(savedNote), deletedNotes)
    }

    @Test
    fun `tapping a swiped-open saved note closes it without opening the editor`() {
        renderComposer()
        val restingLeft = cardLeft()
        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }

        composeTestRule.onNodeWithTag("saved_note_card").performClick()

        assertEquals(restingLeft, cardLeft(), absoluteTolerance = 1f)
        assertNull(assertNotNull(draft).editingNote)
        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        assertEquals(savedNote, assertNotNull(draft).editingNote)
    }

    @Test
    fun `swiping another saved note closes the one already open`() {
        val secondNote =
            Note("n2", null, "Second", null, savedNote.references, null, null, NoteStatus.PRIVATE, null, null)
        draft = draft?.copy(savedNotes = listOf(savedNote, secondNote), isSavedNotesOnly = true)
        renderComposer()
        val cards = { composeTestRule.onAllNodesWithTag("saved_note_card") }
        val restingLeft = cards()[0].fetchSemanticsNode().positionInRoot.x

        cards()[0].performTouchInput { swipeLeft() }
        cards()[1].performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertEquals(restingLeft, cards()[0].fetchSemanticsNode().positionInRoot.x, absoluteTolerance = 1f)
        assertEquals(
            restingLeft - swipeActionWidthPx(),
            cards()[1].fetchSemanticsNode().positionInRoot.x,
            absoluteTolerance = 1f,
        )
    }

    @Test
    fun `in a right-to-left layout a row swipes right to reveal Delete`() {
        var deletes = 0
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SwipeToDeleteRow(
                        label = "Delete",
                        isEnabled = true,
                        isKeptOpen = true,
                        onSwipeStart = {},
                        onDelete = { deletes++ },
                    ) {
                        Box(Modifier.fillMaxWidth().height(100.dp).testTag("row"))
                    }
                }
            }
        }
        val rowLeft = {
            composeTestRule
                .onNodeWithTag("row")
                .fetchSemanticsNode()
                .positionInRoot.x
        }

        composeTestRule.onNodeWithTag("row").performTouchInput { swipeLeft() }
        assertEquals(0f, rowLeft(), absoluteTolerance = 1f)
        composeTestRule.onNodeWithTag("row").performTouchInput { swipeRight() }

        assertEquals(swipeActionWidthPx(), rowLeft(), absoluteTolerance = 1f)
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        assertEquals(1, deletes)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a saved note longer than six lines expands and collapses without opening the editor`() {
        draft = draft?.copy(savedNotes = listOf(savedNote.withContent((1..7).joinToString("\n") { "Line $it" })))
        renderComposer()
        composeTestRule.onNodeWithText("Line 7", substring = true, useUnmergedTree = true).assertTextLayoutLineCount(6)
        val moreButton = composeTestRule.onNodeWithText("More").performScrollTo()
        moreButton.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val touchBounds = moreButton.fetchSemanticsNode().touchBoundsInRoot
        val minimumTouchPx = with(composeTestRule.density) { 48.dp.toPx() }
        assertTrue(touchBounds.width >= minimumTouchPx - 1f, "touch width ${touchBounds.width}")
        assertTrue(touchBounds.height >= minimumTouchPx - 1f, "touch height ${touchBounds.height}")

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
    fun `a note that starts expanded has its full height and Less button from its first frame`() {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                SavedNoteText(
                    text = (1..7).joinToString("\n") { "Line $it" },
                    isEnabled = true,
                    isInitiallyExpanded = true,
                )
            }
        }
        val height = { sevenLineNoteText().fetchSemanticsNode().boundsInRoot.height }
        val firstHeight = height()
        composeTestRule.onNodeWithText("Less").assertIsDisplayed()

        val laterHeights =
            List(10) {
                advanceFrames(1)
                height()
            }
        composeTestRule.mainClock.autoAdvance = true

        assertEquals(List(10) { firstHeight }, laterHeights)
        sevenLineNoteText().assertTextLayoutLineCount(7)
        composeTestRule.onNodeWithText("Less").performClick()
        composeTestRule.waitForIdle()
        assertTrue(height() < firstHeight, "${height()} $firstHeight")
    }

    private fun assertFramesAfterFirstKeepHeight(note: SemanticsNodeInteraction) {
        val firstHeight = note.fetchSemanticsNode().boundsInRoot.height
        repeat(10) {
            advanceFrames(1)
            assertEquals(firstHeight, note.fetchSemanticsNode().boundsInRoot.height)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a collapsed note longer than six lines has its full height and More button from its first frame`() {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(Modifier.testTag("note")) {
                    SavedNoteText(text = (1..7).joinToString("\n") { "Line $it" }, isEnabled = true)
                }
            }
        }

        composeTestRule.onNodeWithText("More").assertIsDisplayed()
        assertFramesAfterFirstKeepHeight(composeTestRule.onNodeWithTag("note"))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a note that starts expanded but fits six lines never shows Less, not even on its first frame`() {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(Modifier.testTag("note")) {
                    SavedNoteText(
                        text = (1..6).joinToString("\n") { "Line $it" },
                        isEnabled = true,
                        isInitiallyExpanded = true,
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
        assertFramesAfterFirstKeepHeight(composeTestRule.onNodeWithTag("note"))
        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
        composeTestRule.onNodeWithText("More").assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a note narrowed past six lines gets its More button in the frame it narrows`() {
        var noteWidth by mutableStateOf(1000.dp)
        val text = (1..30).joinToString(" ") { "word$it" }
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                Box(Modifier.requiredWidth(noteWidth)) { SavedNoteText(text = text, isEnabled = true) }
            }
        }
        composeTestRule.onNodeWithText("More").assertDoesNotExist()
        composeTestRule.mainClock.autoAdvance = false

        noteWidth = 120.dp
        advanceFramesUntil("narrowed") {
            composeTestRule
                .onNodeWithText("word30", substring = true, useUnmergedTree = true)
                .textLayoutLineCount() == 6
        }

        composeTestRule.onNodeWithText("More").assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a note reports each More and Less, and collapsing once its text fits six lines`() {
        val reports = mutableListOf<Boolean>()
        var isSavedExpanded by mutableStateOf(false)
        var text by mutableStateOf((1..7).joinToString("\n") { "Line $it" })
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                SavedNoteText(
                    text = text,
                    isEnabled = true,
                    isInitiallyExpanded = isSavedExpanded,
                    onExpandedChange = {
                        reports += it
                        isSavedExpanded = it
                    },
                )
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(emptyList(), reports)

        composeTestRule.onNodeWithText("More").performClick()
        composeTestRule.onNodeWithText("Less").performClick()
        composeTestRule.onNodeWithText("More").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(true, false, true), reports)

        text = "Short"
        composeTestRule.waitForIdle()

        assertEquals(listOf(true, false, true, false), reports)
        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
        composeTestRule.onNodeWithText("More").assertDoesNotExist()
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

    private fun pressSystemBack() {
        composeTestRule.runOnUiThread(::pressDialogBack)
        composeTestRule.waitForIdle()
    }

    private fun editSavedNote() {
        draft = draft?.editing(savedNote)
    }

    private fun shownCancelButton(): SemanticsNodeInteraction =
        composeTestRule.onNode(hasTestTag("note_cancel_button") and isEnabled())

    @Test
    fun `an edit shows its title over the passage, the visibility control, Cancel and Save in place of the list`() {
        editSavedNote()
        renderComposer()

        composeTestRule.onNodeWithText("Edit").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeTestRule.onNodeWithText("John 3:16-17").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_visibility_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_cancel_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_save_button").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Back").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Close").assertDoesNotExist()
        composeTestRule.onNodeWithText("Delete").assertDoesNotExist()
        composeTestRule.onNodeWithText("Previously Saved").assertDoesNotExist()
        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("note_content_field").assertIsFocused()
    }

    @Test
    fun `an edit lays out its fields in the composer's order`() {
        editSavedNote()
        renderComposer()
        val top = { matcher: SemanticsMatcher ->
            composeTestRule
                .onNode(matcher)
                .fetchSemanticsNode()
                .boundsInRoot.top
        }

        val tops =
            listOf(
                top(hasText("Edit")),
                top(hasTestTag("note_content_field")),
                top(hasContentDescription("yellow")),
                top(hasTestTag("note_cancel_button")),
            )

        assertEquals(tops.sorted(), tops)
        assertEquals(tops.distinct(), tops)
    }

    @Test
    fun `Cancel returns from an unchanged edit to the composer`() {
        renderComposer()
        composeTestRule.onNodeWithTag("saved_note_card").performClick()

        shownCancelButton().performClick()

        assertEquals(1, backRequests)
        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
        composeTestRule.onNodeWithText("Previously Saved").assertIsDisplayed()
        composeTestRule.onNodeWithText("Edit").assertDoesNotExist()
    }

    @Test
    fun `Cancel in a changed edit asks first and goes back once discarded`() {
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")

        shownCancelButton().performClick()
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
        composeTestRule.onNode(hasText("Discard") and hasAnySibling(hasText("Cancel"))).performClick()

        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
        assertEquals("", assertNotNull(draft).content)
    }

    @Test
    fun `system Back in an edit goes back rather than closing the sheet`() {
        editSavedNote()
        renderComposer()

        pressSystemBack()

        assertEquals(1, backRequests)
        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
        composeTestRule.onNodeWithTag("note_composer_sheet").assertIsDisplayed()
    }

    @Test
    fun `system Back in a changed edit right after a redo reports the redone text before asking to discard`() {
        editSavedNote()
        renderComposer()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("!")
        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()
        assertFalse(assertNotNull(draft).hasChanges)

        pressKeyThen(redoKey()) { pressDialogBack() }

        assertEquals(1, backRequests)
        assertEquals(0, dismissalRequests)
        assertEquals("Loved the world!", assertNotNull(draft).content)
        assertEquals(NoteQuestion.Discard(NoteDismissal.BACK), assertNotNull(draft).pendingQuestion)
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
    }

    @Test
    fun `system Back in the composer closes the sheet`() {
        renderComposer()

        pressSystemBack()

        assertEquals(0, backRequests)
        assertNull(draft)
    }

    @Test
    fun `system Back in a changed composer asks before closing`() {
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Unsaved")

        pressSystemBack()

        assertEquals(0, backRequests)
        assertEquals(NoteQuestion.Discard(NoteDismissal.CLOSE), assertNotNull(draft).pendingQuestion)
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
    }

    @Test
    fun `a delete confirmation goes away once its note opens for editing`() {
        renderComposer()
        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        composeTestRule.onNodeWithText("This note will be permanently deleted.").assertIsDisplayed()

        editSavedNote()
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()

        draft = draft?.leavingEdit()
        composeTestRule.onNodeWithTag("saved_note_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()
        assertEquals(emptyList(), deletedNotes)
    }

    @Test
    fun `the composer lists saved notes only until the reader types`() {
        renderComposer()
        composeTestRule.onNodeWithText("Previously Saved").assertIsDisplayed()

        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Typed")
        composeTestRule.onNodeWithText("Previously Saved").assertDoesNotExist()
        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()

        composeTestRule.onNodeWithTag("note_content_field").performTextClearance()
        composeTestRule.onNodeWithTag("saved_note_card").assertIsDisplayed()
    }

    @Test
    fun `the list alone shows its passage and Close, then a progress indicator while it is empty`() {
        draft = draft?.copy(isSavedNotesOnly = true)
        renderComposer()

        composeTestRule.onNodeWithText("John 3:16").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeTestRule.onNodeWithContentDescription("Close").assertIsDisplayed()
        composeTestRule.onNodeWithTag("saved_note_card").assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Previously Saved")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeTestRule.onNodeWithTag("note_content_field").assertDoesNotExist()
        composeTestRule.onNodeWithTag("saved_notes_progress").assertDoesNotExist()

        draft = draft?.copy(savedNotes = emptyList())

        composeTestRule.onNodeWithTag("saved_notes_progress").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Loading").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertNull(draft)
    }

    @Test
    fun `swiping away a dirty saved-note edit asks to discard, cancel keeps the edit and confirm closes the sheet`() {
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Discard"))).performClick()
        composeTestRule.onNodeWithText("Discard note?").assertDoesNotExist()
        composeTestRule.onNodeWithTag("note_content_field").assertIsDisplayed()

        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasText("Discard") and hasAnySibling(hasText("Cancel"))).performClick()
        assertNull(draft)
    }

    @Test
    fun `a list-only reader sees saved notes that cannot be opened, swiped or deleted`() {
        draft = draft?.copy(isSavedNotesOnly = true)
        renderComposer(hasSavedNoteActions = false)

        val card = composeTestRule.onNodeWithTag("saved_note_card")
        card.assertIsDisplayed()
        card.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
        card.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Disabled))
        card.performClick()
        assertEquals(NoteView.SAVED_NOTES, assertNotNull(draft).view)
        card.performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithTag("saved_note_delete_action").assertDoesNotExist()
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()
        assertTrue(
            card
                .fetchSemanticsNode()
                .config
                .getOrElse(SemanticsActions.CustomActions) { emptyList() }
                .isEmpty(),
        )
    }

    @Test
    fun `a delete confirmation is not offered once the note is no longer listed`() {
        renderComposer()
        composeTestRule.onNodeWithTag("saved_note_card").performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        composeTestRule.onNodeWithText("Delete saved note?").assertIsDisplayed()
        val savedNotes = assertNotNull(draft).savedNotes
        draft = draft?.copy(savedNotes = emptyList())
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()

        draft = draft?.copy(savedNotes = savedNotes)
        composeTestRule.onNodeWithTag("saved_note_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Delete saved note?").assertDoesNotExist()
    }

    @Test
    fun `the composer leaves at once while the edit fades in`() {
        val transform = noteSheetViewTransform()

        assertEquals(fadeOut(snap()), transform.initialContentExit)
        assertEquals(fadeIn(tween(200, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))), transform.targetContentEnter)
    }

    @Test
    fun `the composer is disabled while the edit replaces it`() {
        renderComposer()
        composeTestRule.onNodeWithContentDescription("green").performClick()
        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.onNodeWithText("Replace").performClick()
        repeat(2) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }

        val fields = composeTestRule.onAllNodesWithTag("note_content_field").fetchSemanticsNodes()
        assertEquals(listOf(true, false), fields.map { SemanticsProperties.Disabled in it.config })
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("note_content_field").assertCountEquals(1)
    }

    @Test
    fun `the edit's fields rise into place beneath its header`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        val top = { matcher: SemanticsMatcher ->
            composeTestRule
                .onAllNodes(matcher)
                .fetchSemanticsNodes()
                .last()
                .positionInRoot.y
        }
        val field = hasTestTag("note_content_field")
        val title = hasText("Edit")

        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
        val risingGap = top(field) - top(title)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val settledGap = top(field) - top(title)
        assertTrue(risingGap > settledGap + 1f, "$risingGap $settledGap")
    }

    @Test
    fun `the edit's text field takes focus only once the edit is in place`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.onNodeWithTag("saved_note_card").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNode(hasTestTag("note_content_field") and hasText("Loved the world"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, false))
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("note_content_field").assertIsFocused()
    }

    @Test
    fun `changing views eases the sheet's height rather than jumping`() {
        editSavedNote()
        renderComposer()
        val sheet = {
            composeTestRule
                .onNodeWithTag("note_composer_sheet")
                .fetchSemanticsNode()
                .boundsInRoot.height
        }
        val editHeight = sheet()
        composeTestRule.mainClock.autoAdvance = false

        shownCancelButton().performClick()
        val heights =
            List(15) {
                composeTestRule.mainClock.advanceTimeByFrame()
                composeTestRule.waitForIdle()
                sheet()
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        val composerHeight = sheet()

        assertTrue(composerHeight > editHeight, "$editHeight $composerHeight")
        assertTrue(heights.any { it > editHeight + 1f && it < composerHeight - 1f }, "$editHeight $heights")
    }

    @Test
    fun `an emptied list that could not refresh shows an error instead of a progress indicator`() {
        draft = draft?.copy(isSavedNotesOnly = true, savedNotes = emptyList(), hasSavedNotesLoadFailed = true)
        renderComposer()

        composeTestRule.onNodeWithTag("saved_notes_progress").assertDoesNotExist()
        composeTestRule
            .onNodeWithText("This request can’t be completed right now.")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertNull(draft)
    }

    private fun assertSwatchTouchTargetsApart() {
        composeTestRule.waitForIdle()
        val minimumTouchPx = with(composeTestRule.density) { 48.dp.toPx() }
        val touches =
            HighlightColor.entries.map { color ->
                val swatch =
                    composeTestRule.onNodeWithContentDescription(color.name.lowercase()).fetchSemanticsNode()
                val touch = swatch.touchBoundsInRoot
                assertTrue(
                    touch.width >= minimumTouchPx - 1f && touch.height >= minimumTouchPx - 1f,
                    "${color.name} $touch",
                )
                touch.deflate(1f)
            }
        touches.forEachIndexed { index, touch ->
            assertTrue(touches.drop(index + 1).none(touch::overlaps), "swatch $index overlaps another")
        }
    }

    @Test
    fun `an edit's text is larger than the composer's`() {
        renderComposer()
        assertEquals(13.sp, fieldFontSize())

        editSavedNote()
        assertEquals(16.sp, fieldFontSize())
    }

    @Test
    fun `the colors have full-size touch targets that do not overlap in the composer and an edit`() {
        renderComposer()
        assertSwatchTouchTargetsApart()

        editSavedNote()
        assertSwatchTouchTargetsApart()
    }

    @Test
    fun `an edit keeps its title before the visibility control and full-size Cancel and Save at a large font scale`() {
        RuntimeEnvironment.setFontScale(2f)
        editSavedNote()
        renderComposer()

        val title = composeTestRule.onNodeWithText("Edit").fetchSemanticsNode().boundsInRoot
        val visibility = composeTestRule.onNodeWithTag("note_visibility_toggle").fetchSemanticsNode().boundsInRoot
        assertTrue(title.right <= visibility.left, "$title $visibility")
        composeTestRule.onNodeWithText("Edit").assertIsDisplayed()
        val minimumTouchPx = with(composeTestRule.density) { 48.dp.toPx() }
        listOf("note_cancel_button", "note_save_button").forEach { tag ->
            val touch =
                composeTestRule
                    .onNodeWithTag(tag)
                    .performScrollTo()
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .touchBoundsInRoot
            assertTrue(touch.height >= minimumTouchPx - 1f && touch.width >= minimumTouchPx - 1f, "$tag $touch")
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an edit of a long gapped passage at a large font scrolls to its field, Cancel and Save`() {
        RuntimeEnvironment.setFontScale(2f)
        val verses = (1..175 step 2).map { BibleReference(111, "PSA", 119, it) }
        noteReferenceTitle = { references -> "Psalm 119:" + references.joinToString(", ") { "${it.verseStart}" } }
        draft = draft?.editing(Note("n2", null, "Long", null, verses, null, null, NoteStatus.PRIVATE, null, null))
        renderComposer()
        val scrollAreaHeight =
            composeTestRule
                .onNode(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                        hasAnyDescendant(hasTestTag("note_content_field")),
                ).fetchSemanticsNode()
                .size.height

        assertTrue(scrollAreaHeight >= dp(48f), "the header left the fields $scrollAreaHeight px")
        listOf("note_content_field", "note_cancel_button", "note_save_button").forEach { tag ->
            composeTestRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an ordinary edit at a large font opens at its header with the field focused`() {
        RuntimeEnvironment.setFontScale(2f)
        editSavedNote()
        renderComposer()

        composeTestRule.onNodeWithTag("note_content_field").assertIsFocused()
        composeTestRule.onNodeWithText("Edit").assertIsDisplayed()
        assertEquals(0f, composerScrollRange().value())
    }

    private fun cancelLabelAlpha(): Float =
        composeTestRule
            .onNode(hasText("Cancel") and hasAnyAncestor(hasTestTag("note_cancel_button")), useUnmergedTree = true)
            .textLayoutResult()
            .layoutInput.style.color.alpha

    private fun assertCancelDimsWhileSaving() {
        assertEquals(1f, cancelLabelAlpha(), absoluteTolerance = 0.01f)

        draft = draft?.copy(isSaving = true)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("note_cancel_button").assertIsNotEnabled()
        assertEquals(0.5f, cancelLabelAlpha(), absoluteTolerance = 0.01f)
    }

    @Test
    fun `Cancel dims while a save is in flight in the composer`() {
        renderComposer()

        assertCancelDimsWhileSaving()
    }

    @Test
    fun `Cancel dims while a save is in flight in an edit`() {
        editSavedNote()
        renderComposer()

        assertCancelDimsWhileSaving()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a deleted saved note slides toward the start and fades before it leaves`() {
        renderComposer()
        val restingLeft = cardLeft()
        val restingShade = sheetBitmap().darkestShadeIn(titleBounds())
        composeTestRule.mainClock.autoAdvance = false

        draft = draft?.forgetting(savedNote)
        composeTestRule.waitForIdle()
        val frames =
            List(6) {
                advanceFrames(1)
                cardLeft() to sheetBitmap().darkestShadeIn(titleBounds())
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val lefts = frames.map { it.first }
        val shadesWhileOnScreen = frames.filter { (left, shade) -> left < restingLeft - 1f && shade < 0.99f }
        assertTrue(
            lefts.last() < restingLeft - 1f && lefts.zipWithNext().all { (a, b) -> b <= a },
            "$restingLeft $lefts",
        )
        assertTrue(shadesWhileOnScreen.any { (_, shade) -> shade > restingShade + 0.2f }, "$restingShade $frames")
        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()
    }

    @Test
    fun `the note after a deleted one moves up gradually to close the gap`() {
        val notes = manySavedNotes().take(3)
        draft = draft?.copy(savedNotes = notes, isSavedNotesOnly = true)
        renderComposer()
        val firstTop = noteGapBelowHeading("Note 1")
        val deletedTop = noteGapBelowHeading("Note 2")
        val restingTop = noteGapBelowHeading("Note 3")
        composeTestRule.mainClock.autoAdvance = false

        draft = draft?.forgetting(notes[1])
        composeTestRule.waitForIdle()
        val frames =
            List(20) {
                advanceFrames(1)
                noteGapBelowHeading("Note 1") to noteGapBelowHeading("Note 3")
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val tops = listOf(restingTop) + frames.map { it.second }
        val topsBetween = tops.filter { it < restingTop - 1f && it > deletedTop + 1f }.distinct()
        assertEquals(restingTop, tops[1], absoluteTolerance = 1f, "the note jumped as the deletion began: $tops")
        assertTrue(topsBetween.size >= 5, "the note did not move gradually from $restingTop to $deletedTop: $tops")
        assertTrue(tops.zipWithNext().all { (a, b) -> b <= a }, "the note moved down: $tops")
        assertEquals(deletedTop, noteGapBelowHeading("Note 3"), absoluteTolerance = 0.5f)
        assertTrue(frames.all { (first, _) -> abs(first - firstTop) <= 0.5f }, "the first note moved: $frames")
        composeTestRule.onNodeWithText("Note 2", substring = true).assertDoesNotExist()
    }

    private fun noteGapBelowHeading(text: String): Float =
        top(composeTestRule.onNodeWithText(text, substring = true)) -
            top(composeTestRule.onNodeWithText("Previously Saved"))

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `in a right-to-left layout a deleted saved note slides right, toward the start, and fades`() {
        var listed by mutableStateOf(assertNotNull(draft))
        var hostView: View? = null
        composeTestRule.setContent {
            hostView = LocalView.current
            BibleReaderMaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                        SavedNotesSection(
                            draft = listed,
                            isShown = true,
                            noteReferenceTitle = { "John 3:16-17" },
                            isEnabled = true,
                            isInteractive = true,
                            swipedNoteId = null,
                            expandedNoteIds = emptySet(),
                            onSwipe = {},
                            onExpandedChange = { _, _ -> },
                            onEdit = {},
                            onDelete = {},
                        ) {}
                    }
                }
            }
        }
        val titleBoundsInRoot = {
            composeTestRule
                .onNodeWithTag("saved_note_title", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        }
        val titleShade = {
            val view = assertNotNull(hostView)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            composeTestRule.runOnUiThread { view.draw(Canvas(bitmap)) }
            bitmap.darkestShadeIn(titleBoundsInRoot())
        }
        val restingLeft = cardLeft()
        val restingShade = titleShade()
        composeTestRule.mainClock.autoAdvance = false

        listed = listed.forgetting(savedNote)
        composeTestRule.waitForIdle()
        val frames =
            List(6) {
                advanceFrames(1)
                cardLeft() to titleShade()
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val lefts = frames.map { it.first }
        val shadesWhileOnScreen = frames.filter { (left, shade) -> left > restingLeft + 1f && shade < 0.99f }
        assertTrue(
            lefts.last() > restingLeft + 1f && lefts.zipWithNext().all { (a, b) -> b >= a },
            "$restingLeft $lefts",
        )
        assertTrue(shadesWhileOnScreen.any { (_, shade) -> shade > restingShade + 0.2f }, "$restingShade $frames")
        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()
    }

    @Test
    fun `a deleted saved note stays below the heading as it leaves`() {
        renderComposer()
        val restingGap = cardGapBelowHeading()
        composeTestRule.mainClock.autoAdvance = false

        draft = draft?.forgetting(savedNote)
        composeTestRule.waitForIdle()
        val gaps =
            List(6) {
                composeTestRule.mainClock.advanceTimeByFrame()
                composeTestRule.waitForIdle()
                cardGapBelowHeading()
            }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertTrue(gaps.all { abs(it - restingGap) <= 1f }, "$restingGap $gaps")
    }

    private fun cardGapBelowHeading(): Float =
        composeTestRule
            .onNodeWithTag("saved_note_card")
            .fetchSemanticsNode()
            .positionInRoot.y -
            composeTestRule
                .onNodeWithText("Previously Saved")
                .fetchSemanticsNode()
                .positionInRoot.y

    @Test
    fun `an edit starts with the cursor after the note's text`() {
        editSavedNote()
        renderComposer()

        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        composeTestRule.waitForIdle()

        assertEquals("Loved the world!", draft?.content)
    }

    @Test
    fun `a saved note gone for another reason leaves at once`() {
        renderComposer()
        composeTestRule.mainClock.autoAdvance = false

        draft = draft?.copy(savedNotes = emptyList())
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()
        composeTestRule.mainClock.autoAdvance = true
    }

    @Test
    fun `a saved note's title sets only the passage in bold`() {
        renderComposer()

        val title =
            composeTestRule
                .onNodeWithTag("saved_note_title", useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .single()

        assertEquals("You added a note on John 3:16-17", title.text)
        val bold = title.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
        assertEquals(listOf("John 3:16-17"), bold.map { title.text.substring(it.start, it.end) })
    }

    @Test
    fun `pressing a saved note shrinks it slightly`() {
        renderComposer()

        val ratio = pressedCardWidthRatio()

        assertTrue(ratio < 0.99f, "pressed width ratio $ratio")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `with animations off pressing a saved note dims it rather than shrinking it`() {
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        renderComposer()
        val restingShade = sheetBitmap().darkestShadeIn(titleBounds())

        val ratio = pressedCardWidthRatio { sheetBitmap().darkestShadeIn(titleBounds()) > restingShade + 0.1f }

        assertEquals(1f, ratio, absoluteTolerance = 0.001f)
    }

    private fun pressedCardWidthRatio(isDimmedWhilePressed: () -> Boolean = { true }): Float {
        val card = composeTestRule.onNodeWithTag("saved_note_card")
        val restingWidth = card.fetchSemanticsNode().boundsInRoot.width
        composeTestRule.mainClock.autoAdvance = false
        card.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(500)
        composeTestRule.waitForIdle()
        val pressedWidth = card.fetchSemanticsNode().boundsInRoot.width
        assertTrue(isDimmedWhilePressed(), "not dimmed while pressed")
        card.performTouchInput { cancel() }
        composeTestRule.mainClock.autoAdvance = true
        return pressedWidth / restingWidth
    }

    @Test
    fun `two edits before the field redraws both reach the note`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        val field = composeTestRule.onNodeWithTag("note_content_field")

        field.performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("a")) }
        assertEquals("a", assertNotNull(draft).content)
        field.performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("ab")) }
        assertEquals("ab", assertNotNull(draft).content)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals("ab", assertNotNull(draft).content)
    }

    private fun undoKey(): NativeKeyEvent = zKey(NativeKeyEvent.META_CTRL_ON)

    private fun redoKey(): NativeKeyEvent = zKey(NativeKeyEvent.META_CTRL_ON or NativeKeyEvent.META_SHIFT_ON)

    private fun zKey(metaState: Int): NativeKeyEvent {
        val undoKey =
            spyk(
                NativeKeyEvent(
                    0,
                    0,
                    NativeKeyEvent.ACTION_DOWN,
                    NativeKeyEvent.KEYCODE_Z,
                    0,
                    metaState,
                ),
            )
        // Robolectric's key map types a "z" for Ctrl+Z; a device types nothing.
        every { undoKey.unicodeChar } returns 0
        return undoKey
    }

    private fun clickAction(tag: String): () -> Boolean =
        assertNotNull(
            composeTestRule
                .onNodeWithTag(tag)
                .fetchSemanticsNode()
                .config[SemanticsActions.OnClick]
                .action,
        )

    /** Presses [key] in the sheet and then runs [press] in the same turn, before the field reports the change. */
    private fun pressKeyThen(
        key: NativeKeyEvent,
        press: () -> Unit,
    ) {
        val window = assertNotNull(ShadowDialog.getLatestDialog().window)
        composeTestRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(key)
            press()
        }
        composeTestRule.waitForIdle()
    }

    /** Sets the field's text to [text] and then runs [press] in the same turn, before the sheet redraws. */
    private fun typeThen(
        text: String,
        press: () -> Unit,
    ) {
        val setText =
            assertNotNull(
                composeTestRule
                    .onNodeWithTag("note_content_field")
                    .fetchSemanticsNode()
                    .config[SemanticsActions.SetText]
                    .action,
            )
        composeTestRule.runOnUiThread {
            setText(AnnotatedString(text))
            press()
        }
        composeTestRule.waitForIdle()
    }

    /** Presses system Back in the topmost dialog still showing, as a device sends it. */
    private fun pressDialogBack() {
        (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog)
            .onBackPressedDispatcher
            .onBackPressed()
    }

    private fun SemanticsNodeInteraction.assertEditableText(text: String): SemanticsNodeInteraction =
        assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text)))

    @Test
    fun `Save right after typing, before the sheet redraws, saves the typed text`() {
        var savedContent: String? = null
        saveNote = {
            savedContent = draft?.content
            draft = draft?.copy(isSaving = true)
        }
        renderComposer()
        val setText =
            assertNotNull(
                composeTestRule
                    .onNodeWithTag("note_content_field")
                    .fetchSemanticsNode()
                    .config[SemanticsActions.SetText]
                    .action,
            )
        val save = clickAction("note_save_button")

        composeTestRule.runOnUiThread {
            setText(AnnotatedString("Born again"))
            save()
        }
        composeTestRule.waitForIdle()

        assertEquals("Born again", savedContent)
    }

    @Test
    fun `a failed save re-enables the field in step with the draft`() {
        saveNote = { draft = draft?.copy(isSaving = true) }
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        val save = clickAction("note_save_button")
        val window = assertNotNull(ShadowDialog.getLatestDialog().window)

        composeTestRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(undoKey())
            save()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("note_content_field").assertIsNotEnabled()
        draft = draft?.copy(isSaving = false, showsSaveError = true)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("note_content_field").assertIsEnabled().assertEditableText("Loved the world")
        assertEquals("Loved the world", assertNotNull(draft).content)
    }

    @Test
    fun `a sheet shown during a save reports an undo once the save fails`() {
        editSavedNote()
        draft = draft?.copy(isSaving = true)
        renderComposer()
        composeTestRule.waitForIdle()
        draft = draft?.copy(isSaving = false, showsSaveError = true)
        composeTestRule.waitForIdle()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("!")
        assertEquals("Loved the world!", assertNotNull(draft).content)

        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()

        assertEquals("Loved the world", assertNotNull(draft).content)
    }

    @Test
    fun `Save right after an undo saves the undone text`() {
        var savedContent: String? = null
        saveNote = { savedContent = draft?.content }
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        val save = clickAction("note_save_button")

        pressKeyThen(undoKey()) { save() }

        assertEquals("Loved the world", savedContent)
    }

    @Test
    fun `Save right after an undo or a redo in the composer saves the text shown`() {
        val savedContents = mutableListOf<String?>()
        saveNote = { savedContents += draft?.content }
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born again")
        val save = clickAction("note_save_button")

        pressKeyThen(undoKey()) { save() }
        composeTestRule.onNodeWithTag("note_save_button").assertIsEnabled()
        pressKeyThen(redoKey()) { save() }

        assertEquals(listOf<String?>("", "Born again"), savedContents)
    }

    @Test
    fun `system Back in the composer right after a redo keeps the redone text and asks`() {
        renderComposer()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("Born again")
        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()
        assertFalse(assertNotNull(draft).hasChanges)

        pressKeyThen(redoKey()) { pressDialogBack() }

        assertEquals("Born again", assertNotNull(draft).content)
        assertEquals(NoteQuestion.Discard(NoteDismissal.CLOSE), assertNotNull(draft).pendingQuestion)
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
    }

    private fun undoTypedText() {
        renderComposer()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("Born again")
        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()
    }

    /** The note field's top in the sheet's window, which moves with the sheet as it slides. */
    private fun fieldTop(): Float =
        composeTestRule
            .onNodeWithTag("note_content_field")
            .fetchSemanticsNode()
            .positionInWindow.y

    private fun sheetHeight(): Float =
        composeTestRule
            .onNodeWithTag("note_composer_sheet")
            .fetchSemanticsNode()
            .size.height
            .toFloat()

    private fun sheetWindowHeight(): Float =
        assertNotNull(ShadowDialog.getShownDialogs().first().window)
            .decorView.height
            .toFloat()

    /** Advances the paused clock a frame at a time until [isReached], failing after two seconds of frames. */
    private fun advanceFramesUntil(
        description: String,
        isReached: () -> Boolean,
    ) {
        var frames = 0
        while (!isReached()) {
            assertTrue(frames < 120, "the sheet never $description")
            advanceFrames(1)
            frames++
        }
    }

    /**
     * Advances the paused clock until the sheet is fully off screen, and returns the note field's top there, so a test
     * knows the sheet really hid. The field then rests the sheet's height higher, or the window's for a taller sheet,
     * once the sheet is fully expanded.
     */
    private fun advanceUntilSheetHidden(): Float {
        advanceFramesUntil("hid") { fieldTop() >= sheetWindowHeight() }
        advanceFramesUntil("stopped hiding") {
            val top = fieldTop()
            advanceFrames(1)
            fieldTop() == top
        }
        return fieldTop()
    }

    private fun expandedFieldTop(hiddenFieldTop: Float): Float =
        hiddenFieldTop - minOf(sheetHeight(), sheetWindowHeight())

    private fun assertSheetSettlesExpanded(hiddenFieldTop: Float) {
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        assertEquals(expandedFieldTop(hiddenFieldTop), fieldTop(), absoluteTolerance = 1f)
    }

    /** Waits on the paused clock for the question titled [title], then cancels it beside its [otherAnswer]. */
    private fun cancelQuestion(
        title: String,
        otherAnswer: String,
    ) {
        advanceFramesUntil("asked $title") {
            composeTestRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText(otherAnswer))).performClick()
    }

    private fun keepTextOverDiscardQuestion() {
        cancelQuestion("Discard note?", "Discard")
    }

    @Test
    fun `the sheet slides up when it opens`() {
        composeTestRule.mainClock.autoAdvance = false
        renderComposer()
        advanceFrames(1)
        val hiddenFieldTop = fieldTop()

        val frames =
            List(30) {
                advanceFrames(1)
                fieldTop()
            }

        assertTrue(hiddenFieldTop >= sheetWindowHeight(), "the sheet opened already up")
        assertTrue(frames.any { it < hiddenFieldTop && it > frames.last() + 1f }, "the sheet jumped up")
    }

    @Test
    fun `a sheet hidden while its host keeps the draft open returns`() {
        requestDismissal = {}
        renderComposer()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.runOnUiThread { pressDialogBack() }
        val hiddenFieldTop = advanceUntilSheetHidden()

        assertSheetSettlesExpanded(hiddenFieldTop)
    }

    @Test
    fun `a sheet hidden right after a redo returns once the reader keeps the redone text`() {
        undoTypedText()
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) { pressDialogBack() }
        val hiddenFieldTop = advanceUntilSheetHidden()

        keepTextOverDiscardQuestion()

        assertSheetSettlesExpanded(hiddenFieldTop)
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        assertEquals("Born again!", assertNotNull(draft).content)
    }

    @Test
    fun `a sheet hidden right after a redo returns when Replace takes over the discard question`() {
        undoTypedText()
        requestDismissal = {
            askToDiscardOrClose()
            updateDraft { it.openingSavedNote(savedNote) }
        }
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) { pressDialogBack() }
        val hiddenFieldTop = advanceUntilSheetHidden()

        cancelQuestion("Replace unsaved changes?", "Replace")

        assertSheetSettlesExpanded(hiddenFieldTop)
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        assertEquals("Born again!", assertNotNull(draft).content)
    }

    @Test
    fun `a sheet hidden right after a redo returns when a save starts before it hides`() {
        saveNote = { draft = draft?.copy(isSaving = true) }
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        undoTypedText()
        val save = clickAction("note_save_button")
        composeTestRule.mainClock.autoAdvance = false

        pressKeyThen(redoKey()) {
            pressDialogBack()
            save()
        }
        val hiddenFieldTop = advanceUntilSheetHidden()

        assertSheetSettlesExpanded(hiddenFieldTop)
        assertTrue(assertNotNull(draft).isSaving)
        composeTestRule.onNodeWithTag("note_content_field").assertIsNotEnabled()
    }

    /** The sheet's accessibility dismiss action, which dismisses it the way a tap outside it does. */
    private fun sheetDismissAction(): () -> Boolean =
        assertNotNull(
            composeTestRule
                .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
                .fetchSemanticsNode()
                .config[SemanticsActions.Dismiss]
                .action,
        )

    @Test
    fun `a sheet dismissed outside Back right after a redo returns when a save starts before it hides`() {
        saveNote = { draft = draft?.copy(isSaving = true) }
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        undoTypedText()
        val save = clickAction("note_save_button")
        val dismiss = sheetDismissAction()
        composeTestRule.mainClock.autoAdvance = false

        pressKeyThen(redoKey()) {
            dismiss()
            save()
        }
        val hiddenFieldTop = advanceUntilSheetHidden()

        assertSheetSettlesExpanded(hiddenFieldTop)
        assertTrue(assertNotNull(draft).isSaving)
    }

    @Test
    fun `Back while a hidden sheet returns, then keeping the text again, brings the sheet all the way back`() {
        undoTypedText()
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) { pressDialogBack() }
        val hiddenFieldTop = advanceUntilSheetHidden()
        val shownFieldTop = expandedFieldTop(hiddenFieldTop)
        keepTextOverDiscardQuestion()
        advanceFramesUntil("came back up") { fieldTop() < shownFieldTop + dp(40f) }
        assertTrue(fieldTop() > shownFieldTop + 1f, "the sheet came back before Back")

        composeTestRule.runOnUiThread { pressDialogBack() }
        advanceFrames(1)
        keepTextOverDiscardQuestion()

        assertSheetSettlesExpanded(hiddenFieldTop)
    }

    @Test
    fun `Back while a hidden sheet returns during a save brings the sheet all the way back`() {
        saveNote = { draft = draft?.copy(isSaving = true) }
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        undoTypedText()
        val save = clickAction("note_save_button")
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) {
            pressDialogBack()
            save()
        }
        val hiddenFieldTop = advanceUntilSheetHidden()
        val shownFieldTop = expandedFieldTop(hiddenFieldTop)
        advanceFramesUntil("came back up") { fieldTop() < shownFieldTop + dp(40f) }
        assertTrue(fieldTop() > shownFieldTop + 1f, "the sheet came back before Back")

        composeTestRule.runOnUiThread { pressDialogBack() }

        assertSheetSettlesExpanded(hiddenFieldTop)
        assertTrue(assertNotNull(draft).isSaving)
    }

    /**
     * Drags the sheet by [part] to well below the window and lets go on the paused clock, so the drag ends with the
     * sheet exactly at its hidden anchor, and returns the note field's top before the drag.
     */
    private fun swipeSheetToItsHiddenAnchor(part: SemanticsNodeInteraction): Float {
        val shownFieldTop = fieldTop()
        part.performTouchInput {
            down(center)
            moveBy(Offset(0f, sheetWindowHeight()))
        }
        composeTestRule.mainClock.autoAdvance = false
        part.performTouchInput { up() }
        assertTrue(fieldTop() >= sheetWindowHeight(), "the drag ended before the sheet was off screen")
        return shownFieldTop
    }

    private fun noteField(): SemanticsNodeInteraction = composeTestRule.onNodeWithTag("note_content_field")

    /**
     * Drags the sheet by its note field most of the way down and lets go on the paused clock, so Material settles it
     * from part way, and returns the note field's top before the drag.
     */
    private fun swipeSheetPartWay(): Float {
        val shownFieldTop = fieldTop()
        noteField().performTouchInput {
            down(center)
            moveBy(Offset(0f, sheetHeight() * 0.7f))
        }
        composeTestRule.mainClock.autoAdvance = false
        noteField().performTouchInput { up() }
        return shownFieldTop
    }

    /** Advances the paused clock two seconds and checks the note field's top rests at [shownFieldTop]. */
    private fun assertSheetRestsAt(shownFieldTop: Float) {
        advanceFrames(120)
        assertEquals(shownFieldTop, fieldTop(), absoluteTolerance = 1f)
    }

    private fun startBusyDraft(busy: (NoteDraft) -> NoteDraft) {
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born again")
        draft = draft?.let(busy)
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a sheet swiped by its content to its hidden anchor during a save comes back, asking the reader once`() {
        startBusyDraft { it.copy(isSaving = true) }

        assertSheetRestsAt(swipeSheetToItsHiddenAnchor(noteField()))

        assertEquals(1, dismissalRequests)
    }

    @Test
    fun `a sheet swiped by its handle to its hidden anchor during a delete comes back, asking the reader once`() {
        startBusyDraft { it.copy(isDeleting = true) }

        assertSheetRestsAt(swipeSheetToItsHiddenAnchor(composeTestRule.onNodeWithContentDescription("Drag handle")))

        assertEquals(1, dismissalRequests)
    }

    @Test
    fun `a save that fails after the sheet was swiped to its hidden anchor asks no discard question`() {
        startBusyDraft { it.copy(isSaving = true) }
        val shownFieldTop = swipeSheetToItsHiddenAnchor(noteField())
        advanceFrames(30)

        draft = draft?.copy(isSaving = false, showsSaveError = true)

        assertSheetRestsAt(shownFieldTop)
        composeTestRule.onNodeWithText("Discard note?").assertDoesNotExist()
        assertNull(assertNotNull(draft).pendingQuestion)
    }

    @Test
    fun `swiping away a returned sheet once its save fails asks to discard`() {
        startBusyDraft { it.copy(isSaving = true) }
        assertSheetRestsAt(swipeSheetToItsHiddenAnchor(noteField()))
        draft = draft?.copy(isSaving = false)
        composeTestRule.mainClock.autoAdvance = true

        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        assertEquals(2, dismissalRequests)
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
    }

    @Test
    fun `dismissing outside the sheet once a delete ends while a refused swipe rolls back closes it`() {
        draft = draft?.copy(isDeleting = true)
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        renderComposer()
        val dismiss = sheetDismissAction()
        val shownFieldTop = swipeSheetPartWay()
        advanceFrames(2)
        assertTrue(fieldTop() > shownFieldTop + 1f, "the sheet rolled back before the delete ended")

        draft = draft?.copy(isDeleting = false)
        advanceFrames(1)
        composeTestRule.runOnUiThread { dismiss() }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(2, dismissalRequests)
        assertNull(draft)
        composeTestRule.onNodeWithTag("note_composer_sheet").assertDoesNotExist()
    }

    @Test
    fun `Back once a delete ends while a refused swipe rolls back asks to discard a chosen color`() {
        draft = draft?.copy(hexColor = "ffec5b", isDeleting = true)
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        renderComposer()
        val shownFieldTop = swipeSheetPartWay()
        advanceFrames(2)
        assertTrue(fieldTop() > shownFieldTop + 1f, "the sheet rolled back before the delete ended")

        draft = draft?.copy(isDeleting = false)
        advanceFrames(1)
        composeTestRule.runOnUiThread { pressDialogBack() }
        advanceFrames(1)

        assertEquals(2, dismissalRequests)
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
        keepTextOverDiscardQuestion()
        assertSheetRestsAt(shownFieldTop)
    }

    @Test
    fun `Back after keeping the text while a refused swipe rolls back asks again`() {
        renderComposer()
        noteField().performTextInput("Born again")
        composeTestRule.waitForIdle()
        val shownFieldTop = swipeSheetPartWay()
        keepTextOverDiscardQuestion()
        advanceFrames(1)
        assertTrue(fieldTop() > shownFieldTop + 1f, "the sheet rolled back before the text was kept")

        composeTestRule.runOnUiThread { pressDialogBack() }
        advanceFrames(1)

        assertEquals(2, dismissalRequests)
        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
        keepTextOverDiscardQuestion()
        assertSheetRestsAt(shownFieldTop)
    }

    private fun assertSheetHiddenAfterRedoStaysOffScreenWhileAsked() {
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("Born again")
        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) { pressDialogBack() }
        advanceFramesUntil("hid") { fieldTop() >= sheetWindowHeight() }

        val tops =
            List(40) {
                advanceFrames(1)
                fieldTop()
            }

        composeTestRule.onNodeWithText("Discard note?").assertIsDisplayed()
        assertTrue(tops.all { it >= sheetWindowHeight() }, "the sheet rose behind the question: $tops")
        keepTextOverDiscardQuestion()
        assertSheetSettlesExpanded(tops.last())
    }

    @Test
    fun `a sheet hidden right after a redo stays off screen while the discard question is asked`() {
        renderComposer()

        assertSheetHiddenAfterRedoStaysOffScreenWhileAsked()
    }

    @Test
    fun `a sheet hidden right after a redo stays off screen while asked by a host that collects its draft`() {
        composeTestRule.setContent {
            BibleReaderMaterialTheme {
                val collected by remember { snapshotFlow { draft } }.collectAsState(draft)
                collected?.let { current -> SheetUnderTest(current, hasSavedNoteActions = true) }
            }
        }

        assertSheetHiddenAfterRedoStaysOffScreenWhileAsked()
    }

    private fun assertBackJustAfterReturnStartsDuringSave(framesIntoReturn: Int) {
        saveNote = { draft = draft?.copy(isSaving = true) }
        requestDismissal = { if (draft?.isBusy == false) askToDiscardOrClose() }
        undoTypedText()
        val save = clickAction("note_save_button")
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) {
            pressDialogBack()
            save()
        }
        val hiddenFieldTop = advanceUntilSheetHidden()
        advanceFrames(framesIntoReturn)
        val dismissalsBefore = dismissalRequests

        composeTestRule.runOnUiThread { pressDialogBack() }

        assertSheetRestsAt(expandedFieldTop(hiddenFieldTop))
        assertEquals(dismissalsBefore + 1, dismissalRequests)
        assertTrue(assertNotNull(draft).isSaving)
    }

    @Test
    fun `Back on the first frame a hidden sheet returns during a save brings the sheet all the way back`() {
        assertBackJustAfterReturnStartsDuringSave(framesIntoReturn = 0)
    }

    @Test
    fun `Back on the second frame a hidden sheet returns during a save brings the sheet all the way back`() {
        assertBackJustAfterReturnStartsDuringSave(framesIntoReturn = 1)
    }

    private fun swipeAwayAndKeepText() {
        composeTestRule.onNodeWithTag("note_composer_sheet").performTouchInput { swipeDown() }
        composeTestRule.onNode(hasText("Cancel") and hasAnySibling(hasText("Discard"))).performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a sheet the reader catches as it returns still asks each time it is swiped away`() {
        undoTypedText()
        composeTestRule.mainClock.autoAdvance = false
        pressKeyThen(redoKey()) { pressDialogBack() }
        val hiddenFieldTop = advanceUntilSheetHidden()
        keepTextOverDiscardQuestion()
        advanceFramesUntil("came part way back") { fieldTop() < sheetWindowHeight() - dp(24f) }

        noteField().performTouchInput { swipeUp(startY = top, endY = top - dp(16f)) }
        assertSheetSettlesExpanded(hiddenFieldTop)

        swipeAwayAndKeepText()
        swipeAwayAndKeepText()
        assertSheetSettlesExpanded(hiddenFieldTop)
    }

    @Test
    fun `a change names the view it was made in, even once another is open`() {
        editSavedNote()
        renderComposer()
        composeTestRule.waitForIdle()
        val editKey = assertNotNull(draft).viewKey
        val pickGreen =
            assertNotNull(
                composeTestRule
                    .onNodeWithContentDescription("green")
                    .fetchSemanticsNode()
                    .config[SemanticsActions.OnClick]
                    .action,
            )
        val toggleVisibility = clickAction("note_visibility_toggle")
        val setText =
            assertNotNull(
                composeTestRule
                    .onNodeWithTag("note_content_field")
                    .fetchSemanticsNode()
                    .config[SemanticsActions.SetText]
                    .action,
            )
        changedViewKeys.clear()

        composeTestRule.runOnUiThread {
            draft = draft?.leavingEdit()
            pickGreen()
            toggleVisibility()
            setText(AnnotatedString("Late"))
            assertEquals(listOf(editKey, editKey, editKey), changedViewKeys)
        }
    }

    @Test
    fun `Cancel in an edit right after undoing the only change goes back without asking`() {
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        val cancel = clickAction("note_cancel_button")

        pressKeyThen(undoKey()) { cancel() }

        assertNull(assertNotNull(draft).pendingQuestion)
        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
    }

    @Test
    fun `system Back right after undoing the only change goes back without asking`() {
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")

        pressKeyThen(undoKey()) { pressDialogBack() }

        assertNull(assertNotNull(draft).pendingQuestion)
        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
    }

    @Test
    fun `Cancel right after undoing the only change closes without asking`() {
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born again")
        val cancel =
            assertNotNull(
                composeTestRule
                    .onNodeWithText("Cancel")
                    .fetchSemanticsNode()
                    .config[SemanticsActions.OnClick]
                    .action,
            )

        pressKeyThen(undoKey()) { cancel() }

        assertNull(draft)
    }

    @Test
    fun `Cancel in an edit right after typing asks before discarding the typed text`() {
        editSavedNote()
        renderComposer()
        val cancel = clickAction("note_cancel_button")

        typeThen("Loved the world!") { cancel() }

        assertEquals(NoteQuestion.Discard(NoteDismissal.BACK), assertNotNull(draft).pendingQuestion)
        assertEquals("Loved the world!", assertNotNull(draft).content)
    }

    @Test
    fun `selecting text in an edit and cancelling leaves the composer empty`() {
        editSavedNote()
        renderComposer()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.assertIsFocused()
        field.performTextInputSelection(TextRange(0, 5))

        shownCancelButton().performClick()
        composeTestRule.waitForIdle()

        val composer = assertNotNull(draft)
        assertEquals(NoteView.COMPOSER, composer.view)
        assertEquals("", composer.content)
        assertFalse(composer.hasChanges)
        assertEquals(emptyList(), contentFromClosedViews)
    }

    @Test
    fun `the text field is disabled while a save is in flight`() {
        draft = draft?.copy(isSaving = true)
        renderComposer()

        composeTestRule.onNodeWithTag("note_content_field").assertIsNotEnabled()
    }

    @Test
    fun `text, visibility and color changed before the sheet redraws all reach the note`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule
            .onNodeWithTag("note_content_field")
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Born again")) }
        composeTestRule.onNodeWithTag("note_visibility_toggle").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithContentDescription("green").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val edited = assertNotNull(draft)
        assertEquals("Born again", edited.content)
        assertTrue(edited.isPublic)
        assertEquals("b4ffc1", edited.hexColor)
    }

    /**
     * The saved state of a host the sheet is shown from, saved and restored as an activity's is across process death.
     * The sheet's dialog saves its fields here rather than in the composition's registry.
     */
    private class SavedStateHost(
        restoredState: Bundle?,
    ) : SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry.createUnsafe(this)
        private val controller = SavedStateRegistryController.create(this)

        init {
            controller.performAttach()
            controller.performRestore(restoredState)
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

        fun save(): Bundle = Bundle().also(controller::performSave)
    }

    private var savedStateHost = SavedStateHost(null)
    private var isHostShown by mutableStateOf(true)

    /**
     * Recreates the host from [savedState] with [restoredDraft]: the open draft, as the ViewModel keeps it across a
     * configuration change, or `null`, as when the app returns after its process died.
     */
    private fun recreateHost(
        savedState: Bundle,
        restoredDraft: NoteDraft?,
    ) {
        isHostShown = false
        composeTestRule.waitForIdle()
        savedStateHost = SavedStateHost(savedState)
        draft = restoredDraft
        isHostShown = true
        composeTestRule.waitForIdle()
    }

    private fun renderComposerInSavedStateHost() {
        composeTestRule.setContent {
            if (isHostShown) {
                val host = savedStateHost
                AndroidView(
                    factory = { context ->
                        ComposeView(context).apply {
                            id = SAVED_STATE_HOST_ID
                            setViewTreeSavedStateRegistryOwner(host)
                            setContent {
                                BibleReaderMaterialTheme {
                                    draft?.let { current -> SheetUnderTest(current, hasSavedNoteActions = true) }
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    @Test
    fun `text the sheet saved before the process died does not return in a new draft`() {
        renderComposerInSavedStateHost()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Private thoughts")
        val savedState = composeTestRule.runOnIdle { savedStateHost.save() }

        recreateHost(savedState, restoredDraft = null)
        draft = NoteDraft(listOf(BibleReference(111, "JHN", 3, 16)), emptySet(), "John 3:16", "user:b")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("note_content_field").assertEditableText("")
        assertEquals("", assertNotNull(draft).content)
    }

    @Test
    fun `an open draft's text survives a configuration change through the draft`() {
        renderComposerInSavedStateHost()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("Born again")
        val savedState = composeTestRule.runOnIdle { savedStateHost.save() }

        recreateHost(savedState, restoredDraft = draft)

        composeTestRule.onNodeWithTag("note_content_field").assertEditableText("Born again")
        assertEquals("Born again", assertNotNull(draft).content)
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit after a configuration change returns the list to where its note was`() {
        draft = draft?.copy(savedNotes = manySavedNotes(), isSavedNotesOnly = true)
        renderComposerInSavedStateHost()
        lastSavedNote().performScrollTo()
        val openedTop = top(lastSavedNote())
        lastSavedNote().performClick()
        composeTestRule.waitForIdle()
        val savedState = composeTestRule.runOnIdle { savedStateHost.save() }

        recreateHost(savedState, restoredDraft = draft)
        shownCancelButton().performClick()
        composeTestRule.waitForIdle()

        lastSavedNote().assertIsDisplayed()
        assertEquals(openedTop, top(lastSavedNote()), absoluteTolerance = 1f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Cancel in an edit after a configuration change returns the list to its note below one still expanded`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote(), isSavedNotesOnly = true)
        renderComposerInSavedStateHost()

        assertCancelKeepsPlaceBelowExpandedNote {
            val savedState = composeTestRule.runOnIdle { savedStateHost.save() }
            recreateHost(savedState, restoredDraft = draft)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `an expanded saved note keeps its Less button and the list its place from the first frame after recreation`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote(), isSavedNotesOnly = true)
        renderComposerInSavedStateHost()
        expandLongNote()
        composeTestRule.onNodeWithText("Note 4", substring = true).performScrollTo()
        val savedScroll = scrollRangeAround("saved_note_card").value()
        assertTrue(savedScroll > 0f, "the list does not scroll on this screen")
        val openDraft = draft
        val savedState = composeTestRule.runOnIdle { savedStateHost.save() }
        recreateHost(savedState, restoredDraft = null)

        composeTestRule.mainClock.autoAdvance = false
        draft = openDraft
        advanceFramesUntil("showed its notes") {
            composeTestRule.onAllNodesWithTag("saved_note_card").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) {
            longNoteText().assertTextLayoutLineCount(LONG_NOTE_LINE_COUNT)
            composeTestRule.onNodeWithText("Less").assertExists()
            assertEquals(savedScroll, scrollRangeAround("saved_note_card").value())
            advanceFrames(1)
        }
        composeTestRule.mainClock.autoAdvance = true

        composeTestRule.onNodeWithText("Less").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        longNoteText().assertTextLayoutLineCount(6)
    }

    private fun assertRecreationKeepsBottom(beforeScrolling: () -> Unit = {}) {
        renderComposerInSavedStateHost()
        beforeScrolling()
        val openDraft = draft
        assertBottomKept(
            leave = {
                val savedState = composeTestRule.runOnIdle { savedStateHost.save() }
                recreateHost(savedState, restoredDraft = null)
            },
            comeBack = { draft = openDraft },
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `recreation returns the list of long collapsed notes to its very bottom`() {
        draft = draft?.copy(savedNotes = manyLongSavedNotes(), isSavedNotesOnly = true)

        assertRecreationKeepsBottom()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `recreation returns the composer with long collapsed notes to its very bottom`() {
        draft = draft?.copy(savedNotes = manyLongSavedNotes())

        assertRecreationKeepsBottom()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `recreation returns the composer to its very bottom with its expanded note still expanded`() {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote().take(1) + manyLongSavedNotes().drop(1))

        assertRecreationKeepsBottom {
            composeTestRule.onAllNodesWithText("More")[0].performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }

        longNoteText().assertTextLayoutLineCount(LONG_NOTE_LINE_COUNT)
        composeTestRule.onNodeWithText("Less").assertExists()
    }

    private fun assertExpandedNoteStartsCollapsedOnAnotherPassage(beforeSaving: () -> Unit = {}) {
        draft = draft?.copy(savedNotes = savedNotesBelowLongNote(), isSavedNotesOnly = true)
        renderComposerInSavedStateHost()
        expandLongNote()
        beforeSaving()
        val savedState = composeTestRule.runOnIdle { savedStateHost.save() }

        recreateHost(savedState, restoredDraft = null)
        draft =
            NoteDraft(
                listOf(BibleReference(111, "JHN", 3, 17)),
                emptySet(),
                "John 3:17",
                "user:a",
                savedNotes = savedNotesBelowLongNote(),
                isSavedNotesOnly = true,
            )
        composeTestRule.waitForIdle()
        longNoteText().assertTextLayoutLineCount(6)

        composeTestRule.onAllNodesWithTag("saved_note_card")[1].performScrollTo().performClick()
        shownCancelButton().performClick()
        composeTestRule.waitForIdle()

        longNoteText().assertTextLayoutLineCount(6)
        composeTestRule.onNodeWithText("Less").assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a note expanded in a list still open when saved starts collapsed on another passage, even after an edit`() {
        assertExpandedNoteStartsCollapsedOnAnotherPassage()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a note expanded before an edit was open when saved starts collapsed on another passage, even after an edit`() {
        assertExpandedNoteStartsCollapsedOnAnotherPassage {
            lastSavedNote().performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun `reopening a note while its discarded edit is still leaving shows the note's saved text`() {
        editSavedNote()
        renderComposer()
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        shownCancelButton().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.onNode(hasText("Discard") and hasAnySibling(hasText("Cancel"))).performClick()
        advanceFrames(3)
        composeTestRule.onNodeWithTag("saved_note_card").performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(3)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("note_content_field").assertEditableText("Loved the world")
        assertEquals("Loved the world", assertNotNull(draft).content)
    }

    @Test
    fun `cancelling while the composer a note replaced is still leaving shows an empty composer`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule
            .onNodeWithTag("note_content_field")
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Typed")) }
        composeTestRule.onNodeWithTag("saved_note_card").performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(1)
        composeTestRule.onNodeWithText("Replace").performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(1)
        shownCancelButton().performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(3)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
        composeTestRule.onNodeWithTag("note_content_field").assertEditableText("")
        assertEquals("", assertNotNull(draft).content)
    }

    @Test
    fun `the list's progress indicator is centered in the sheet`() {
        draft = draft?.copy(isSavedNotesOnly = true, savedNotes = emptyList())
        renderComposer()

        val sheet = composeTestRule.onNodeWithTag("note_composer_sheet").fetchSemanticsNode().boundsInRoot
        val progress = composeTestRule.onNodeWithTag("saved_notes_progress").fetchSemanticsNode().boundsInRoot
        assertEquals(sheet.center.x, progress.center.x, absoluteTolerance = 1f)
    }

    @Test
    fun `undoing an edit from a keyboard reaches the note`() {
        editSavedNote()
        renderComposer()
        val field = composeTestRule.onNodeWithTag("note_content_field")
        field.performTextInput("!")

        composeTestRule.waitForIdle()
        assertEquals("Loved the world!", draft?.content)
        field.performKeyPress(KeyEvent(undoKey()))
        composeTestRule.waitForIdle()

        field.assert(hasText("Loved the world"))
        assertEquals("Loved the world", draft?.content)
    }

    @Test
    fun `a note opened just after leaving another edit starts with its own cursor at the end`() {
        val shortNote = savedNote.withContent("Hi")
        val longNote =
            Note("n2", null, "Second note", null, savedNote.references, null, null, NoteStatus.PRIVATE, null, null)
        draft = draft?.copy(savedNotes = listOf(shortNote, longNote))?.editing(shortNote)
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        shownCancelButton().performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(3)
        composeTestRule
            .onNode(hasTestTag("saved_note_card") and hasText("Second note", substring = true))
            .performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(3)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(longNote, assertNotNull(draft).editingNote)
        composeTestRule.onNodeWithTag("note_content_field").performTextInput("!")
        composeTestRule.waitForIdle()
        assertEquals("Second note!", assertNotNull(draft).content)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `Cancel part way into an edit hides the edit at once`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("saved_note_card").performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(6)
        val editTitle = composeTestRule.onNodeWithText("Edit").fetchSemanticsNode().boundsInWindow
        assertTrue(sheetBitmap().darkestShadeIn(editTitle) < 0.5f, "the edit is not showing yet")

        shownCancelButton().performSemanticsAction(SemanticsActions.OnClick)
        advanceFrames(1)
        val shade = sheetBitmap().darkestShadeIn(editTitle)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertTrue(shade > 0.5f, "Edit still shows at shade $shade")
        assertEquals(NoteView.COMPOSER, assertNotNull(draft).view)
        composeTestRule.onNodeWithText("Edit").assertDoesNotExist()
    }

    @Test
    fun `the list's progress indicator waits until its last deleted note has left`() {
        draft = draft?.copy(isSavedNotesOnly = true)
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        draft = draft?.forgetting(savedNote)
        composeTestRule.waitForIdle()
        advanceFrames(3)
        composeTestRule.onNodeWithTag("saved_note_card").assertExists()
        composeTestRule.onNodeWithTag("saved_notes_progress").assertDoesNotExist()
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("saved_notes_progress").assertIsDisplayed()
    }

    @Test
    fun `typing in the composer drops a saved note that is still leaving`() {
        renderComposer()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
        draft = draft?.forgetting(savedNote)
        composeTestRule.waitForIdle()
        advanceFrames(2)
        composeTestRule.onNodeWithTag("saved_note_card").assertExists()

        draft = draft?.edited(content = "Typed")
        advanceFrames(1)

        composeTestRule.onNodeWithText("Previously Saved").assertDoesNotExist()
        composeTestRule.onNodeWithTag("saved_note_card").assertDoesNotExist()
        composeTestRule.mainClock.autoAdvance = true
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `the composer's header scrolls with its field and Save at a large font on a short screen`() {
        RuntimeEnvironment.setFontScale(2f)
        draft = draft?.copy(referenceTitle = List(30) { "John 3:${it + 1}" }.joinToString(", "))
        renderComposer()

        val title = assertNotNull(draft).referenceTitle
        val titleTop = {
            composeTestRule
                .onNodeWithText(title)
                .fetchSemanticsNode()
                .positionInRoot.y
        }
        val restingTitleTop = titleTop()

        composeTestRule.onNodeWithTag("note_content_field").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_save_button").performScrollTo().assertIsDisplayed()
        assertTrue(titleTop() < restingTitleTop - 1f, "the header stayed at $restingTitleTop")
    }

    private fun assertDeleteReachableOnTallNote(scrollFraction: Float) {
        val note = savedNote.withContent((1..60).joinToString("\n") { "Long $it" })
        draft = draft?.copy(savedNotes = listOf(note), isSavedNotesOnly = true)
        renderComposer()
        composeTestRule.onNodeWithText("More").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        val range = scrollRangeAround("saved_note_card")
        val scrollTarget = range.maxValue() * scrollFraction
        composeTestRule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                    hasAnyDescendant(hasTestTag("saved_note_card")),
            ).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scrollTarget - range.value()) }
        composeTestRule.waitForIdle()
        val cardNode = composeTestRule.onNodeWithTag("saved_note_card")
        val visible = cardNode.fetchSemanticsNode().boundsInRoot
        val card = unclippedBounds(cardNode)
        assertTrue(card.height > dp(400f), "the note is taller than the screen: $card")
        cardNode.performTouchInput { swipeLeft() }

        val button = unclippedBounds(composeTestRule.onNodeWithTag("saved_note_delete_action"))
        assertTrue(button.top >= visible.top && button.bottom <= visible.bottom, "$button is not within $visible")
        composeTestRule.onNodeWithTag("saved_note_delete_action").performClick()
        composeTestRule.onNodeWithText("Delete saved note?").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Delete shows on an expanded note taller than the screen swiped open at its top`() {
        assertDeleteReachableOnTallNote(scrollFraction = 0f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Delete shows on an expanded note taller than the screen swiped open part way down`() {
        assertDeleteReachableOnTallNote(scrollFraction = 0.3f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h400dp")
    fun `Delete shows on an expanded note taller than the screen swiped open at its bottom`() {
        assertDeleteReachableOnTallNote(scrollFraction = 1f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `Delete's label stays within the gap below the last saved note`() {
        assertDeleteLabelFitsBelowLastCard()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `Delete's label stays within the gap below the last saved note at a large font scale`() {
        RuntimeEnvironment.setFontScale(2f)

        assertDeleteLabelFitsBelowLastCard()
    }

    private fun unclippedBounds(node: SemanticsNodeInteraction): Rect =
        node.fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    private fun assertDeleteLabelFitsBelowLastCard() {
        val note =
            Note("n1", null, "Loved the world", null, savedNote.references, null, null, NoteStatus.PRIVATE, null, null)
        draft = draft?.copy(savedNotes = listOf(note), isSavedNotesOnly = true)
        renderComposer()
        composeTestRule.onNodeWithTag("saved_note_card").performScrollTo().performTouchInput { swipeLeft() }

        val card = unclippedBounds(composeTestRule.onNodeWithTag("saved_note_card"))
        val button = unclippedBounds(composeTestRule.onNodeWithTag("saved_note_delete_action"))
        val label = unclippedBounds(composeTestRule.onNodeWithText("Delete", useUnmergedTree = true))
        assertEquals(card.center.y, button.center.y, absoluteTolerance = 1f)
        assertTrue(label.top >= button.bottom && label.bottom <= card.bottom + dp(16f), "$card $button $label")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a saved note without a color or a readable time has no footer`() {
        val time = "2026-11-27T13:08:52Z"
        draft =
            draft?.copy(
                isSavedNotesOnly = true,
                savedNotes =
                    listOf(
                        Note("a", null, "None", null, savedNote.references, null, null, NoteStatus.PRIVATE, null, null),
                        Note("b", null, "Bad", "zz", savedNote.references, null, null, NoteStatus.PRIVATE, "?", null),
                        Note(
                            "c",
                            null,
                            "Timed",
                            null,
                            savedNote.references,
                            null,
                            null,
                            NoteStatus.PRIVATE,
                            time,
                            null,
                        ),
                    ),
            )
        renderComposer()
        val gapBelowText = { text: String ->
            val card =
                composeTestRule
                    .onNode(hasTestTag("saved_note_card") and hasText(text, substring = true))
                    .performScrollTo()
                    .fetchSemanticsNode()
                    .boundsInRoot
            card.bottom -
                composeTestRule
                    .onNodeWithText(text, useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .boundsInRoot.bottom
        }

        assertEquals(dp(28f), gapBelowText("None"), absoluteTolerance = 1f)
        assertEquals(dp(28f), gapBelowText("Bad"), absoluteTolerance = 1f)
        assertTrue(gapBelowText("Timed") > dp(28f) + dp(12f), "a readable time keeps its footer")
    }
}
