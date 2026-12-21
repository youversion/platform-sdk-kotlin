package com.youversion.platform.reader

import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.highlights.models.BibleHighlight
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.HighlightRequest
import com.youversion.platform.reader.sheets.HighlightColor
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleReaderViewModelHighlightsTests {
    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var bibleHighlightsRepository: BibleHighlightsRepository
    private lateinit var viewModel: BibleReaderViewModel

    private val defaultReference =
        BibleReference(
            versionId = 1,
            bookUSFM = "GEN",
            chapter = 1,
        )
    private val verseOne = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
    private val verseTwo = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2)
    private val verseThree = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 3)

    private val yellow = "#ffff00"
    private val blue = "#0000ff"

    private val highlightsByReference = mutableMapOf<BibleReference, List<BibleHighlight>>()
    private val cachedHighlights = MutableStateFlow(emptyList<BibleHighlight>())

    private val highlightRequestState = MutableStateFlow<HighlightRequest?>(null)

    // Injected sign-in and permission state. Both default to the signed-in-and-granted case so the add/remove tests
    // exercise the immediate-apply path; the permission-flow and sign-in tests flip them before acting.
    private var isUserSignedIn = true
    private var isHighlightsPermissionGranted = true
    private var isSignInAllowed = true

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        val bibleReaderRepository = mockk<BibleReaderRepository>(relaxed = true)
        every { bibleReaderRepository.produceBibleReference(any()) } returns defaultReference
        every { bibleReaderRepository.highlightRequestChanges } returns highlightRequestState
        every { bibleReaderRepository.highlightRequest } answers { highlightRequestState.value }
        every { bibleReaderRepository.highlightRequest = any() } answers {
            highlightRequestState.value = firstArg()
        }

        bibleHighlightsRepository = mockk(relaxed = true)
        every { bibleHighlightsRepository.highlights(overlapping = any()) } answers {
            highlightsByReference[firstArg<BibleReference>()] ?: emptyList()
        }
        every { bibleHighlightsRepository.highlights } returns cachedHighlights

        viewModel =
            BibleReaderViewModel(
                bibleReference = null,
                fontDefinitionProvider = null,
                bibleVersionRepository = mockk(relaxed = true),
                bibleReaderRepository = bibleReaderRepository,
                userSettingsRepository = mockk(relaxed = true),
                bibleChapterRepository = mockk(relaxed = true),
                languageRepository = mockk(relaxed = true),
                bibleHighlightsRepository = bibleHighlightsRepository,
                copyManager = mockk(relaxed = true),
                shareManager = mockk(relaxed = true),
                isSignedIn = { isUserSignedIn },
                hasHighlightsPermission = { isHighlightsPermissionGranted },
                isSignInEnabled = { isSignInAllowed },
            )
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
        highlightsByReference.clear()
    }

    private fun selectVerses(vararg references: BibleReference) {
        references.forEach { viewModel.onAction(BibleReaderViewModel.Action.OnVerseTap(it)) }
    }

    private fun highlight(
        reference: BibleReference,
        hexColor: String,
    ) {
        highlightsByReference[reference] = listOf(BibleHighlight(bibleReference = reference, hexColor = hexColor))
        cachedHighlights.value = highlightsByReference.values.flatten()
    }

    // ----- AddHighlight

    @Test
    fun `AddHighlight highlights the selected verses and clears the selection`() {
        selectVerses(verseOne, verseTwo)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        verify { bibleHighlightsRepository.addHighlights(match { it.toSet() == setOf(verseOne, verseTwo) }, yellow) }
        assertTrue(
            viewModel.state.value.selectedVerses
                .isEmpty(),
        )
        assertFalse(viewModel.state.value.showsVerseActionSheet)
    }

    @Test
    fun `AddHighlight with no selection does not call the repository`() {
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    // ----- RemoveHighlight

    @Test
    fun `RemoveHighlight forwards the selection and color to the repository and clears the selection`() {
        selectVerses(verseOne, verseTwo)

        viewModel.onAction(BibleReaderViewModel.Action.RemoveHighlight(yellow))

        verify {
            bibleHighlightsRepository.removeHighlights(
                match { it.toSet() == setOf(verseOne, verseTwo) },
                matchingColor = yellow,
            )
        }
        assertTrue(
            viewModel.state.value.selectedVerses
                .isEmpty(),
        )
        assertFalse(viewModel.state.value.showsVerseActionSheet)
    }

    @Test
    fun `RemoveHighlight with no selection does not call the repository`() {
        viewModel.onAction(BibleReaderViewModel.Action.RemoveHighlight(yellow))

        verify(exactly = 0) { bibleHighlightsRepository.removeHighlights(any(), any<String>()) }
    }

    // ----- Highlights permission flow

    @Test
    fun `AddHighlight applies immediately and shows no prompt when permission is granted`() {
        isHighlightsPermissionGranted = true
        selectVerses(verseOne)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        verify { bibleHighlightsRepository.addHighlights(any(), yellow) }
        assertFalse(viewModel.state.value.showsDataExchangeConfirmation)
    }

    @Test
    fun `AddHighlight without permission shows the confirmation and applies nothing`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne, verseTwo)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        assertTrue(viewModel.state.value.showsDataExchangeConfirmation)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `AddHighlight without permission keeps the verse selection`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne, verseTwo)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        assertEquals(setOf(verseOne, verseTwo), viewModel.state.value.selectedVerses)
    }

    @Test
    fun `RemoveHighlight without permission shows the confirmation and applies nothing`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)

        viewModel.onAction(BibleReaderViewModel.Action.RemoveHighlight(yellow))

        assertTrue(viewModel.state.value.showsDataExchangeConfirmation)
        verify(exactly = 0) { bibleHighlightsRepository.removeHighlights(any(), any<String>()) }
    }

    @Test
    fun `confirming the prompt dismisses it and starts the grant flow`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        viewModel.onAction(BibleReaderViewModel.Action.ConfirmDataExchange)

        assertFalse(viewModel.state.value.showsDataExchangeConfirmation)
        assertTrue(viewModel.state.value.shouldStartDataExchangeFlow)
    }

    @Test
    fun `a granted flow applies the highlight request and clears the selection`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne, verseTwo)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))
        viewModel.onAction(BibleReaderViewModel.Action.ConfirmDataExchange)

        viewModel.onAction(BibleReaderViewModel.Action.DataExchangeCompleted(isHighlightsGranted = true))

        verify { bibleHighlightsRepository.addHighlights(match { it.toSet() == setOf(verseOne, verseTwo) }, yellow) }
        assertTrue(
            viewModel.state.value.selectedVerses
                .isEmpty(),
        )
        assertFalse(viewModel.state.value.shouldStartDataExchangeFlow)
    }

    @Test
    fun `a non-granted flow applies nothing and keeps the selection`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))
        viewModel.onAction(BibleReaderViewModel.Action.ConfirmDataExchange)

        viewModel.onAction(BibleReaderViewModel.Action.DataExchangeCompleted(isHighlightsGranted = false))

        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
        assertEquals(setOf(verseOne), viewModel.state.value.selectedVerses)
        assertFalse(viewModel.state.value.shouldStartDataExchangeFlow)
    }

    @Test
    fun `cancelling the prompt clears the highlight request so a later grant applies nothing`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        viewModel.onAction(BibleReaderViewModel.Action.CancelDataExchange)
        viewModel.onAction(BibleReaderViewModel.Action.DataExchangeCompleted(isHighlightsGranted = true))

        assertFalse(viewModel.state.value.showsDataExchangeConfirmation)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `cancelling the prompt keeps the verse selection`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne, verseTwo)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        viewModel.onAction(BibleReaderViewModel.Action.CancelDataExchange)

        assertEquals(setOf(verseOne, verseTwo), viewModel.state.value.selectedVerses)
    }

    @Test
    fun `changing the verse selection clears a highlight request so a later grant applies nothing`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        selectVerses(verseTwo)
        viewModel.onAction(BibleReaderViewModel.Action.DataExchangeCompleted(isHighlightsGranted = true))

        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `a held highlight applies once permission is granted`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        isHighlightsPermissionGranted = true
        viewModel.onAction(BibleReaderViewModel.Action.HighlightsPermissionGranted)

        verify { bibleHighlightsRepository.addHighlights(match { it.toSet() == setOf(verseOne) }, yellow) }
    }

    @Test
    fun `a held highlight is kept while permission is still absent`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        viewModel.onAction(BibleReaderViewModel.Action.HighlightsPermissionGranted)

        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
        assertTrue(viewModel.state.value.hasHighlightRequest)
    }

    @Test
    fun `tapping a color again after declining prompts again`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))
        viewModel.onAction(BibleReaderViewModel.Action.CancelDataExchange)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(blue))

        assertTrue(viewModel.state.value.showsDataExchangeConfirmation)
    }

    @Test
    fun `recoloring an existing highlight without permission is gated too`() {
        isHighlightsPermissionGranted = false
        highlight(verseOne, yellow)
        selectVerses(verseOne)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(blue))

        assertTrue(viewModel.state.value.showsDataExchangeConfirmation)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    // ----- Signed-out continuation

    @Test
    fun `a signed-out highlight change is dropped where sign-in is disabled`() {
        isUserSignedIn = false
        isSignInAllowed = false
        selectVerses(verseOne)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))
        viewModel.onAction(BibleReaderViewModel.Action.RemoveHighlight(yellow))

        assertFalse(viewModel.state.value.shouldStartSignIn)
        assertFalse(viewModel.state.value.hasHighlightRequest)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
        verify(exactly = 0) { bibleHighlightsRepository.removeHighlights(any(), any<String>()) }
    }

    @Test
    fun `a signed-in highlight change applies where sign-in is disabled`() {
        isSignInAllowed = false
        selectVerses(verseOne)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        verify { bibleHighlightsRepository.addHighlights(listOf(verseOne), yellow) }
    }

    @Test
    fun `a signed-out tap starts sign-in and shows no confirmation yet`() {
        isUserSignedIn = false
        selectVerses(verseOne)

        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        assertTrue(viewModel.state.value.shouldStartSignIn)
        assertFalse(viewModel.state.value.showsDataExchangeConfirmation)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `signing in without permission continues into the confirmation`() {
        isUserSignedIn = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        isUserSignedIn = true
        isHighlightsPermissionGranted = false
        viewModel.onAction(BibleReaderViewModel.Action.SignInCompleted)

        assertFalse(viewModel.state.value.shouldStartSignIn)
        assertTrue(viewModel.state.value.showsDataExchangeConfirmation)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `signing in with permission applies the highlight immediately`() {
        isUserSignedIn = false
        selectVerses(verseOne, verseTwo)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        isUserSignedIn = true
        isHighlightsPermissionGranted = true
        viewModel.onAction(BibleReaderViewModel.Action.SignInCompleted)

        verify { bibleHighlightsRepository.addHighlights(match { it.toSet() == setOf(verseOne, verseTwo) }, yellow) }
        assertFalse(viewModel.state.value.showsDataExchangeConfirmation)
        assertTrue(
            viewModel.state.value.selectedVerses
                .isEmpty(),
        )
    }

    @Test
    fun `the highlight requested before sign-in carries its original verses and color through the grant`() {
        isUserSignedIn = false
        selectVerses(verseOne, verseTwo)
        viewModel.onAction(BibleReaderViewModel.Action.RemoveHighlight(yellow))

        isUserSignedIn = true
        isHighlightsPermissionGranted = false
        viewModel.onAction(BibleReaderViewModel.Action.SignInCompleted)
        viewModel.onAction(BibleReaderViewModel.Action.ConfirmDataExchange)
        viewModel.onAction(BibleReaderViewModel.Action.DataExchangeCompleted(isHighlightsGranted = true))

        verify {
            bibleHighlightsRepository.removeHighlights(
                match { it.toSet() == setOf(verseOne, verseTwo) },
                matchingColor = yellow,
            )
        }
    }

    @Test
    fun `abandoning sign-in applies nothing and keeps the verse selection`() {
        isUserSignedIn = false
        selectVerses(verseOne, verseTwo)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        viewModel.onAction(BibleReaderViewModel.Action.CancelSignIn)

        assertFalse(viewModel.state.value.shouldStartSignIn)
        assertEquals(setOf(verseOne, verseTwo), viewModel.state.value.selectedVerses)
        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `a sign-in that did not complete drops the held highlight`() {
        isUserSignedIn = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        // Sign-in is awaited before this action is dispatched, so a reader still signed out here cancelled it or it
        // failed. Holding the highlight on would apply it to a verse they never re-selected, on whichever sign-in
        // happens next.
        viewModel.onAction(BibleReaderViewModel.Action.SignInCompleted)

        assertFalse(viewModel.state.value.shouldStartSignIn)
        assertFalse(viewModel.state.value.showsDataExchangeConfirmation)
        assertFalse(viewModel.state.value.hasHighlightRequest)

        isUserSignedIn = true
        isHighlightsPermissionGranted = true
        viewModel.onAction(BibleReaderViewModel.Action.HighlightsPermissionGranted)

        verify(exactly = 0) { bibleHighlightsRepository.addHighlights(any(), any()) }
    }

    @Test
    fun `clearing the verse selection keeps a held highlight so the grant still applies it`() {
        isHighlightsPermissionGranted = false
        selectVerses(verseOne)
        viewModel.onAction(BibleReaderViewModel.Action.AddHighlight(yellow))

        // The selection is cleared for reasons other than the reader changing their mind — a reader recreated during
        // the browser grant restores its version and clears the selection. That must not discard the held highlight.
        viewModel.onAction(BibleReaderViewModel.Action.ClearVerseSelection)

        assertTrue(viewModel.state.value.hasHighlightRequest)

        isHighlightsPermissionGranted = true
        viewModel.onAction(BibleReaderViewModel.Action.HighlightsPermissionGranted)

        verify { bibleHighlightsRepository.addHighlights(match { it.toSet() == setOf(verseOne) }, yellow) }
    }

    // ----- Color presence

    @Test
    fun `a palette color is selected only once every selected verse carries it, without reselecting`() {
        highlight(verseOne, HighlightColor.Yellow.hexColor)
        selectVerses(verseOne, verseTwo)
        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"), swatchSummary())

        highlight(verseTwo, HighlightColor.Yellow.hexColor)

        assertEquals(listOf("ffec5b*", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"), swatchSummary())
    }

    @Test
    fun `no swatch is selected when nothing is selected`() {
        highlight(verseOne, HighlightColor.Yellow.hexColor)

        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"), swatchSummary())
    }

    @Test
    fun `a color saved in short form or another case counts as its palette color or its own color`() {
        highlight(verseOne, "#FFEC5B")
        highlight(verseTwo, "#ff0")

        selectVerses(verseOne)
        assertEquals(listOf("#ffec5b*", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"), swatchSummary())
        viewModel.onAction(BibleReaderViewModel.Action.ClearVerseSelection)

        selectVerses(verseTwo)
        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff", "#ff0*"), swatchSummary())
    }

    // ----- Swatches (Swift BibleReaderHighlightColors.swatches)

    private fun swatchSummary() =
        viewModel.state.value.highlightSwatches
            .map { "${it.hexColor}${if (it.isSelected) "*" else ""}" }

    @Test
    fun `swatches list the palette unselected when the selection has no highlight`() {
        selectVerses(verseOne)

        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"), swatchSummary())
    }

    @Test
    fun `a palette color on only some selected verses is one unselected swatch`() {
        highlight(verseOne, HighlightColor.Yellow.hexColor)
        selectVerses(verseOne, verseTwo)

        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff"), swatchSummary())
    }

    @Test
    fun `a saved palette color with alpha is selected in its palette position under its saved value`() {
        highlight(verseOne, "#80DFDCFF")
        selectVerses(verseOne)

        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "#80dfdcff*"), swatchSummary())
    }

    @Test
    fun `a color outside the palette gets its own selected swatch after the palette`() {
        highlight(verseOne, "#a1b2c3")
        highlight(verseTwo, "#ffec5b")
        selectVerses(verseOne, verseTwo)

        assertEquals(listOf("ffec5b", "b4ffc1", "bbf4ff", "ffdca7", "ffcff8", "dfdcff", "#a1b2c3*"), swatchSummary())
    }
}
