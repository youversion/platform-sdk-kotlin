package com.youversion.platform.ui.views

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.core.utilities.exceptions.BibleVersionApiException
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleTextCategory
import com.youversion.platform.ui.views.rendering.BibleTextCategoryAttribute
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import com.youversion.platform.ui.views.rendering.isVisible
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A loaded chapter, held apart from the composable that draws it so a host can lay the blocks out itself.
 *
 * Build one with [rememberBibleTextBlocksState] and hand it to [bibleTextBlocks].
 */
@PlatformInternalApi
@Immutable
public class BibleTextBlocksState internal constructor(
    /** How far the load named by the state's reference has got. */
    public val loadingPhase: BibleTextLoadingPhase,
    internal val blocks: List<BibleTextBlock>,
    /** The options [blocks] were styled with, which they are drawn with until a restyle replaces them. */
    internal val textOptions: BibleTextOptions,
    internal val highlights: Map<BibleReference, Color>,
    /** Whether the Bible version reads right to left, which can differ from the device's direction. */
    public val isVersionRightToLeft: Boolean,
    /** The tap targets of every block's verse indicators, shared so overlapping targets resolve across blocks. */
    internal val verseIndicatorTargets: VerseIndicatorTargets,
) {
    // Blocks that render as nothing are dropped up front so an index into this list is also an index into the
    // items the chapter emits, which is what makes a block addressable as a scroll target.
    internal val visibleBlocks: List<BibleTextBlock> = blocks.filter { it.isVisible }

    /** Each verse the chapter tags, mapped to the first and last blocks holding it. */
    private val blocksByVerse: Map<BibleReference, IntRange> by lazy {
        buildMap {
            visibleBlocks.forEachIndexed { index, block ->
                block.verses().forEach { verse -> put(verse, (get(verse)?.first ?: index)..index) }
            }
        }
    }

    /**
     * The position among the emitted blocks of the first one covering [reference], or null when no block does —
     * including while the chapter is still loading.
     */
    internal fun indexOfBlockContaining(reference: BibleReference): Int? {
        if (loadingPhase != BibleTextLoadingPhase.SUCCESS) return null
        blocksByVerse[reference]?.let { return it.first }
        return blocksCovering(listOf(reference))?.first
    }

    /**
     * The positions among the emitted blocks from the first to the last one covering any of [references], or null when
     * no block does, including while the chapter is still loading.
     */
    internal fun blocksCovering(references: List<BibleReference>): IntRange? {
        if (loadingPhase != BibleTextLoadingPhase.SUCCESS) return null
        val covering = blocksByVerse.filterKeys { verse -> references.any { it.overlaps(verse) } }.values
        if (covering.isEmpty()) return null
        return covering.minOf { it.first }..covering.maxOf { it.last }
    }
}

/**
 * Loads the chapter, or the passage within it, named by [reference] and keeps it for as long as it is composed.
 *
 * The returned state is replaced whenever the load moves on, so read it during composition rather than holding on
 * to a copy of it.
 *
 * A change of [textOptions] once the chapter has loaded is a restyle: the chapter keeps its current blocks and
 * [BibleTextLoadingPhase.SUCCESS] until the restyled ones arrive, and a restyle that fails leaves the chapter as it
 * was styled rather than swapping text that loaded fine for an error.
 *
 * A change of [reference] unloads the chapter in the composition that made it, rather than a frame later when the
 * load starts. Held across that frame, the state would offer the chapter just left as this reference's blocks, and
 * report the success that loading it was.
 */
@PlatformInternalApi
@Composable
public fun rememberBibleTextBlocksState(
    reference: BibleReference,
    textOptions: BibleTextOptions = BibleTextOptions(),
): BibleTextBlocksState {
    var blocks by remember(reference) { mutableStateOf<List<BibleTextBlock>>(emptyList()) }
    var styledOptions by remember(reference) { mutableStateOf(textOptions) }
    var loadingPhase by remember(reference) { mutableStateOf(BibleTextLoadingPhase.INACTIVE) }
    var isVersionRightToLeft by remember { mutableStateOf(false) }
    val verseIndicatorTargets = remember { VerseIndicatorTargets() }
    val versionRepository: BibleVersionRepository = PlatformKoinGraph.koinApplication.koin.get()
    val chapterRepository: BibleChapterRepository = PlatformKoinGraph.koinApplication.koin.get()
    val highlightsRepository: BibleHighlightsRepository = PlatformKoinGraph.koinApplication.koin.get()

    val cachedHighlights by highlightsRepository.highlights.collectAsStateWithLifecycle()
    val configState by YouVersionPlatformConfiguration.configState.collectAsStateWithLifecycle()
    val isSignedIn = configState?.isSignedIn == true

    // Reading highlights needs both an account and that account's consent. Without either there is nothing on the
    // server to fetch and the request would only come back unauthorized or refused, so it is not made at all.
    val hasHighlightsAccess =
        isSignedIn &&
            configState?.grantedPermissionValues?.contains(YouVersionPermissions.HIGHLIGHTS) == true

    LaunchedEffect(reference) {
        if (hasHighlightsAccess) {
            highlightsRepository.ensureHighlightsForChapterLoaded(reference)
        }
    }

    // Nothing else re-triggers a load when access is gained while the reader is already viewing a chapter, whether
    // that was by signing in or by granting the highlights permission. Force a refresh only on the false -> true
    // transition so their highlights appear immediately, without bypassing the per-chapter throttle on every re-entry.
    var hadHighlightsAccess by remember { mutableStateOf(hasHighlightsAccess) }
    LaunchedEffect(hasHighlightsAccess) {
        if (hasHighlightsAccess && !hadHighlightsAccess) {
            highlightsRepository.ensureHighlightsForChapterLoaded(reference, forceReload = true)
        }
        hadHighlightsAccess = hasHighlightsAccess
    }

    val readerColorScheme = MaterialTheme.readerColorScheme
    val wordsOfChristColor = textOptions.resolvedWordsOfChristColor(readerColorScheme)
    val textColor = textOptions.resolvedTextColor()
    val highlights =
        remember(cachedHighlights, reference, readerColorScheme, hasHighlightsAccess) {
            if (hasHighlightsAccess) {
                highlightColorsForReference(cachedHighlights, reference, readerColorScheme)
            } else {
                emptyMap()
            }
        }

    LaunchedEffect(reference, textOptions, wordsOfChristColor, textColor) {
        val isRestyling = loadingPhase == BibleTextLoadingPhase.SUCCESS

        fun fail(phase: BibleTextLoadingPhase) {
            if (!isRestyling) loadingPhase = phase
        }

        if (!isRestyling) loadingPhase = BibleTextLoadingPhase.LOADING
        try {
            isVersionRightToLeft = versionRepository.version(reference.versionId).isRightToLeft

            val loadedBlocks =
                BibleVersionRendering.textBlocks(
                    bibleChapterRepository = chapterRepository,
                    reference = reference,
                    renderVerseNumbers = textOptions.renderVerseNumbers,
                    footnoteMode = textOptions.footnoteMode,
                    renderHeadlines = textOptions.renderHeadlines,
                    footnoteMarker = textOptions.footnoteMarker,
                    textColor = textColor,
                    wocColor = wordsOfChristColor,
                    fonts = BibleTextFonts(fontFamily = textOptions.fontFamily, baseSize = textOptions.fontSize),
                )

            if (loadedBlocks != null) {
                blocks = loadedBlocks
                styledOptions = textOptions
                loadingPhase = BibleTextLoadingPhase.SUCCESS
            } else {
                fail(BibleTextLoadingPhase.FAILED)
            }
        } catch (_: BibleVersionApiException) {
            fail(BibleTextLoadingPhase.NOT_PERMITTED)
        } catch (e: CancellationException) {
            fail(BibleTextLoadingPhase.INACTIVE)
            throw e
        } catch (e: Exception) {
            println("loadBlocks unexpected error: $e")
            fail(BibleTextLoadingPhase.FAILED)
        }
    }

    return remember(loadingPhase, blocks, styledOptions, highlights, isVersionRightToLeft) {
        BibleTextBlocksState(
            loadingPhase = loadingPhase,
            blocks = blocks,
            textOptions = styledOptions,
            highlights = highlights,
            isVersionRightToLeft = isVersionRightToLeft,
            verseIndicatorTargets = verseIndicatorTargets,
        )
    }
}

/**
 * Emits the chapter held by [state] as one item per block, so a host's own header and footer can share a list with
 * it. A [layoutState] given here learns where each verse was laid out, so the host can scroll to one.
 *
 * Each block lays out in its version's direction, overriding the host's
 * [androidx.compose.ui.platform.LocalLayoutDirection] inside it. The host's own header and footer items keep the
 * device's direction.
 *
 * Until the load succeeds this is a single placeholder item instead. A non-null [focusedReference] draws the
 * verses it covers at full strength and dims everything else, the rest of the block holding them included. One
 * no block covers is ignored, since dimming every block would fade the chapter while pointing at nothing.
 *
 * A verse number [verseIndicatorStyle] gives a style to is drawn as an indicator over any highlight, and a tap on it
 * reaches [onVerseIndicatorTap] instead of [onVerseTap]. Verse numbers in table blocks are not marked.
 *
 * Blocks are keyed by position: no reader option changes how many blocks a chapter has, so a restyle keeps each
 * index on the same block. A setting that adds or drops blocks, such as headings, would need stable keys.
 */
@PlatformInternalApi
public fun LazyListScope.bibleTextBlocks(
    state: BibleTextBlocksState,
    selectedVerses: Set<BibleReference> = emptySet(),
    focusedReference: BibleReference? = null,
    layoutState: BibleTextLayoutState? = null,
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)? = null,
    onFootnoteTap: ((reference: BibleReference, footNotes: List<AnnotatedString>) -> Unit)? = null,
    verseIndicatorStyle: ((BibleReference) -> BibleVerseIndicatorStyle?)? = null,
    onVerseIndicatorTap: ((BibleReference) -> Unit)? = null,
) {
    if (state.loadingPhase != BibleTextLoadingPhase.SUCCESS) {
        item { StandardPlaceholder(state.loadingPhase) }
        return
    }

    // A verse this chapter renders no block for cannot be focused, so the focus is dropped here rather than
    // dimming every block on its behalf.
    val coveredFocus = focusedReference?.takeIf { state.indexOfBlockContaining(it) != null }

    itemsIndexed(state.visibleBlocks) { index, block ->
        val isFocused = coveredFocus != null && block.covers(coveredFocus)
        val isDimmed = coveredFocus != null && !isFocused
        // Both start undimmed so the dim is animated on even when the block is composed with the focus
        // already set, which is how the chapter arrives once a search result is chosen.
        val blockAlpha = remember { Animatable(1f) }
        LaunchedEffect(isDimmed) {
            blockAlpha.animateTo(if (isDimmed) DIMMED_BLOCK_ALPHA else 1f, DIM_ANIMATION_SPEC)
        }
        // A block is a whole paragraph, which usually holds more verses than the one in focus, so the block
        // covering it is left at full strength and dims those others from the inside.
        val unfocusedAlpha = remember { Animatable(1f) }
        val blockFocus = coveredFocus.takeIf { isFocused }
        // The reference is held until the fade has finished, so the verses it dimmed come back up rather
        // than snapping to full strength the moment the focus lifts.
        var fadingFocus by remember { mutableStateOf<BibleReference?>(null) }
        LaunchedEffect(blockFocus) {
            if (blockFocus != null) {
                fadingFocus = blockFocus
            }
            unfocusedAlpha.animateTo(if (blockFocus != null) DIMMED_BLOCK_ALPHA else 1f, DIM_ANIMATION_SPEC)
            fadingFocus = blockFocus
        }
        val focusModifier =
            when {
                isFocused -> Modifier.testTag("focused_block")
                isDimmed -> Modifier.testTag("dimmed_block")
                else -> Modifier
            }

        ProvideVersionDirection(isRightToLeft = state.isVersionRightToLeft) {
            CompositionLocalProvider(LocalVerseIndicatorTargets provides state.verseIndicatorTargets) {
                Column(modifier = Modifier.fillMaxWidth().alpha(blockAlpha.value).then(focusModifier)) {
                    BibleBlockContent(
                        visibleBlocks = state.visibleBlocks,
                        index = index,
                        textOptions = state.textOptions,
                        selectedVerses = selectedVerses,
                        highlights = state.highlights,
                        focusedReference = fadingFocus,
                        unfocusedAlpha = unfocusedAlpha.value,
                        layoutState = layoutState,
                        onVerseTap = onVerseTap,
                        onFootnoteTap = onFootnoteTap,
                        verseIndicatorStyle = verseIndicatorStyle,
                        onVerseIndicatorTap = onVerseIndicatorTap,
                    )
                }
            }
        }
    }
}

/**
 * Draws the block at [index] of [visibleBlocks], picking the table or single-run renderer for it and turning a
 * tap on it into either a footnote or a verse.
 *
 * The whole list is needed rather than the one block because a footnote tap gathers the footnotes of the
 * chapter, and because a block is placed against the margin of the one before it.
 */
@Composable
internal fun BibleBlockContent(
    visibleBlocks: List<BibleTextBlock>,
    index: Int,
    textOptions: BibleTextOptions,
    selectedVerses: Set<BibleReference>,
    highlights: Map<BibleReference, Color>,
    focusedReference: BibleReference? = null,
    unfocusedAlpha: Float = 1f,
    layoutState: BibleTextLayoutState? = null,
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)?,
    onFootnoteTap: ((reference: BibleReference, footNotes: List<AnnotatedString>) -> Unit)?,
    verseIndicatorStyle: ((BibleReference) -> BibleVerseIndicatorStyle?)? = null,
    onVerseIndicatorTap: ((BibleReference) -> Unit)? = null,
) {
    val block = visibleBlocks[index]
    val coroutineScope = rememberCoroutineScope()

    if (block.rows.isEmpty()) {
        BibleTextBlock(
            block = block,
            blockIndex = index,
            textOptions = textOptions,
            isFirstBlock = index == 0,
            previousMarginBottom = if (index == 0) 0.dp else visibleBlocks[index - 1].marginBottom,
            selectedVerses = selectedVerses,
            highlights = highlights,
            focusedReference = focusedReference,
            unfocusedAlpha = unfocusedAlpha,
            layoutState = layoutState,
            verseIndicatorStyle = verseIndicatorStyle,
            onVerseIndicatorTap = onVerseIndicatorTap,
            onClick = { localPosition, textLayoutResult ->
                coroutineScope.launch {
                    val characterIndex = textLayoutResult.getOffsetForPosition(localPosition)
                    val laidOutText = textLayoutResult.layoutInput.text

                    val tappedRef =
                        laidOutText
                            .getStringAnnotations(
                                tag = BibleReferenceAttribute.NAME,
                                start = characterIndex,
                                end = characterIndex,
                            ).firstOrNull()
                            ?.item
                            ?.let {
                                BibleReference.fromAnnotation(it)
                            }

                    if (tappedRef != null) {
                        val tappedFootnote =
                            laidOutText
                                .getStringAnnotations(
                                    tag = BibleTextCategoryAttribute.NAME,
                                    start = characterIndex,
                                    end = characterIndex,
                                ).firstOrNull {
                                    it.item == BibleTextCategory.FOOTNOTE_MARKER.name ||
                                        it.item == BibleTextCategory.FOOTNOTE_IMAGE.name
                                }

                        if (tappedFootnote != null) {
                            val footNotes =
                                visibleBlocks.flatMap { it.footnotes }.filter { footnote ->
                                    val referenceAnnotation =
                                        footnote
                                            .getStringAnnotations(
                                                tag = BibleReferenceAttribute.NAME,
                                                start = 0,
                                                end = footnote.text.length,
                                            ).firstOrNull()
                                    referenceAnnotation?.let { annotation ->
                                        tappedRef == BibleReference.fromAnnotation(annotation.item)
                                    } == true
                                }

                            onFootnoteTap?.invoke(tappedRef, footNotes)
                        } else {
                            onVerseTap?.invoke(tappedRef, localPosition)
                        }
                    }
                }
            },
        )
    } else {
        BibleTableBlock(
            block = block,
            textOptions = textOptions,
            selectedVerses = selectedVerses,
            highlights = highlights,
            focusedReference = focusedReference,
            unfocusedAlpha = unfocusedAlpha,
            onVerseTap = onVerseTap,
        )
    }
}

private fun BibleTextBlock.verses(): Sequence<BibleReference> {
    val texts = if (rows.isEmpty()) listOf(text) else rows.flatten()
    return texts.asSequence().flatMap { candidate ->
        candidate
            .getStringAnnotations(
                tag = BibleReferenceAttribute.NAME,
                start = 0,
                end = candidate.length,
            ).asSequence()
            .map { BibleReference.fromAnnotation(it.item) }
    }
}

internal fun BibleTextBlock.covers(reference: BibleReference): Boolean = verses().any { it.overlaps(reference) }

private const val DIMMED_BLOCK_ALPHA = 0.4f

// The reader on Swift fades the focus over half a second of easeInOut, which Compose has no named easing for.
private val DIM_ANIMATION_SPEC = tween<Float>(durationMillis = 500, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f))
