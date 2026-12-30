package com.youversion.platform.ui.views

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil

/**
 * How far past the viewport's edge a verse is taken to reach when it goes on in a block the list has not laid out, whose
 * height is therefore unknown.
 */
private const val UNSEEN_BLOCK_REACH_PX = 16f

/**
 * Where a verse or a group of verses starts and ends vertically, in pixels.
 *
 * @property top The top of its first line.
 * @property bottom The bottom of its last line.
 */
@PlatformInternalApi
@Immutable
public class VerseVerticalSpan(
    public val top: Float,
    public val bottom: Float,
) {
    /** The distance from [top] to [bottom], never negative. */
    public val height: Float
        get() = (bottom - top).coerceAtLeast(0f)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VerseVerticalSpan) return false
        return top == other.top && bottom == other.bottom
    }

    override fun hashCode(): Int = 31 * top.hashCode() + bottom.hashCode()

    override fun toString(): String = "VerseVerticalSpan(top=$top, bottom=$bottom)"
}

/**
 * Where the verses of the blocks [bibleTextBlocks] has on screen were laid out, so a host can find a verse within
 * the chapter rather than only the block holding it.
 *
 * Only blocks the list has composed are known, and table blocks never report by [verseBounds], so a verse in either is
 * not found there. [verseVerticalSpanInViewport] still measures a table block as a whole. Placed blocks are snapshot
 * state, so reading [verseBounds] in composition or a snapshotFlow updates as blocks are laid out.
 */
@PlatformInternalApi
@Stable
public class BibleTextLayoutState internal constructor(
    private val blocksState: State<BibleTextBlocksState>,
) {
    private val placedBlocks = mutableStateMapOf<Int, PlacedBlock>()

    /**
     * The area [reference] takes up, relative to the top-left of the list item holding it, or null when the
     * block it starts in is not composed or not yet laid out with its current text. A verse wrapping onto another
     * line spans the block's full width.
     */
    public fun verseBounds(reference: BibleReference): Rect? {
        val blocks = blocksState.value
        val index = blocks.indexOfBlockContaining(reference) ?: return null
        val placed = placedBlocks[index]?.takeIf { it.text === blocks.visibleBlocks[index].text } ?: return null
        return placed.boundsOf(reference)
    }

    /**
     * From the top of the first to the bottom of the last of [references], in the coordinates of [listState]'s
     * `layoutInfo`, or null when none of them is on screen or the chapter has not loaded. [leadingItemCount] is how many
     * of the host's own items come before the chapter's.
     *
     * Verses may share a block, or go on over several. Verses in a table block count as the whole block. Verses that
     * go on in a block above or below the ones on screen reach just past that edge of the viewport, so they never look
     * fully in view. Reading this in layout, draw, or a snapshotFlow follows the list as it scrolls.
     */
    public fun verseVerticalSpanInViewport(
        listState: LazyListState,
        references: List<BibleReference>,
        leadingItemCount: Int,
    ): VerseVerticalSpan? {
        val blocks = blocksState.value
        val covering = blocks.blocksCovering(references) ?: return null
        val layoutInfo = listState.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        val verses = references.toSet()
        val spans =
            visibleItems.mapNotNull { item ->
                val index = item.index - leadingItemCount
                if (index !in covering) return@mapNotNull null
                val block = blocks.visibleBlocks[index]
                if (block.rows.isEmpty()) {
                    placedBlocks[index]?.takeIf { it.text === block.text }?.verticalSpanOf(verses, item.offset)
                } else {
                    VerseVerticalSpan(item.offset.toFloat(), (item.offset + item.size).toFloat())
                        .takeIf { verses.any(block::covers) }
                }
            }
        if (spans.isEmpty()) return null
        val top = spans.minOf { it.top }
        val bottom = spans.maxOf { it.bottom }
        val hasMoreAbove = covering.first < visibleItems.first().index - leadingItemCount
        val hasMoreBelow = covering.last > visibleItems.last().index - leadingItemCount
        return VerseVerticalSpan(
            top = if (hasMoreAbove) minOf(top, layoutInfo.viewportStartOffset - UNSEEN_BLOCK_REACH_PX) else top,
            bottom = if (hasMoreBelow) maxOf(bottom, layoutInfo.viewportEndOffset + UNSEEN_BLOCK_REACH_PX) else bottom,
        )
    }

    /**
     * Brings the line [reference] starts on to the top of [listState], as [scrollToVerse] does, and animates the way
     * there when [isAnimated]. Returns false only when the chapter renders no block for it.
     */
    public suspend fun revealVerse(
        listState: LazyListState,
        reference: BibleReference,
        leadingItemCount: Int,
        isAnimated: Boolean,
    ): Boolean {
        if (!isAnimated) return scrollToVerse(listState, reference, leadingItemCount)
        val index = blocksState.value.indexOfBlockContaining(reference) ?: return false
        val itemIndex = leadingItemCount + index
        if (verseBounds(reference) == null) animateUntilMeasured(listState, reference, itemIndex)
        listState.animateScrollToItem(itemIndex, verseBounds(reference)?.let { ceil(it.top).toInt() } ?: 0)
        return true
    }

    /**
     * Animates [listState] towards item [itemIndex] until the item is reached or [reference] in it is laid out. It stops
     * at the first sight of the verse because going on to the item's top would overshoot a verse further down and then
     * have to turn back.
     */
    private suspend fun animateUntilMeasured(
        listState: LazyListState,
        reference: BibleReference,
        itemIndex: Int,
    ) {
        coroutineScope {
            var isMeasured = false
            val scrollJob = launch { listState.animateScrollToItem(itemIndex) }
            val measureJob =
                launch {
                    snapshotFlow { verseBounds(reference) }.first { it != null }
                    isMeasured = true
                    scrollJob.cancel()
                }
            scrollJob.join()
            measureJob.cancel()
            if (scrollJob.isCancelled && !isMeasured) {
                throw CancellationException("Scroll interrupted")
            }
        }
    }

    /**
     * Scrolls [listState] so the line [reference] starts on sits at the top, with [leadingItemCount] being how many
     * of the host's own items come before the chapter's. When the verse's line is unknown, such as in a table
     * block, the top of its block is brought to the top instead, which still counts as found. Returns false only
     * when the chapter renders no block for it.
     */
    public suspend fun scrollToVerse(
        listState: LazyListState,
        reference: BibleReference,
        leadingItemCount: Int,
    ): Boolean {
        val index = blocksState.value.indexOfBlockContaining(reference) ?: return false
        val itemIndex = leadingItemCount + index
        listState.scrollToItem(itemIndex)
        verseBounds(reference)?.let { listState.scrollToItem(itemIndex, ceil(it.top).toInt()) }
        return true
    }

    /**
     * Keeps the line at the top of [listState] in place when the chapter is restyled, which would otherwise reflow the
     * block holding it and leave the reader on another line. Runs until cancelled.
     *
     * The reader's place is held as the block's position in the chapter plus its text, so a restyle that adds or
     * drops blocks before it, such as toggling headings, is not followed and leaves the list where it was.
     */
    public suspend fun keepReadingPosition(
        listState: LazyListState,
        leadingItemCount: Int,
    ) {
        var anchor: ReadingAnchor? = null
        snapshotFlow { blocksState.value.visibleBlocks }.collectLatest { blocks ->
            anchor?.let { restore(it, blocks, listState, leadingItemCount) }
            snapshotFlow { readingAnchor(blocks, listState, leadingItemCount, current = anchor) }
                .collect { anchor = it }
        }
    }

    /**
     * Where the reader is in [blocks], or [current] while the block at the top is still laid out with text a restyle
     * has since replaced, since that layout cannot tell where the reader is yet.
     */
    private fun readingAnchor(
        blocks: List<BibleTextBlock>,
        listState: LazyListState,
        leadingItemCount: Int,
        current: ReadingAnchor?,
    ): ReadingAnchor? {
        val index = listState.firstVisibleItemIndex - leadingItemCount
        val block = blocks.getOrNull(index) ?: return null
        val placed = placedBlocks[index] ?: return null
        if (placed.text !== block.text) return current
        val layout = placed.layout
        val y = listState.firstVisibleItemScrollOffset - placed.origin.y
        val line = layout.getLineForVerticalPosition(y)
        val lineHeight = layout.getLineBottom(line) - layout.getLineTop(line)
        val fractionIntoLine = if (lineHeight > 0f) (y - layout.getLineTop(line)) / lineHeight else 0f
        return ReadingAnchor(
            index,
            block.text.text,
            layout.getLineStart(line),
            fractionIntoLine.coerceIn(0f, 1f),
        )
    }

    /**
     * Scrolls back to [anchor] once its block is laid out with the restyled text, unless the list has been laid out
     * without that block on screen, since the reader has then scrolled away from it. A scroll by the reader at that
     * moment wins, and the restore is dropped rather than ending [keepReadingPosition].
     */
    private suspend fun restore(
        anchor: ReadingAnchor,
        blocks: List<BibleTextBlock>,
        listState: LazyListState,
        leadingItemCount: Int,
    ) {
        val block = blocks.getOrNull(anchor.blockIndex)?.takeIf { it.text.text == anchor.text } ?: return
        val itemIndex = leadingItemCount + anchor.blockIndex
        val (placed, _) =
            snapshotFlow {
                val placed = placedBlocks[anchor.blockIndex]?.takeIf { it.text === block.text }
                placed to listState.layoutInfo.visibleItemsInfo.any { it.index == itemIndex }
            }.first { (placed, isVisible) -> placed != null || !isVisible }
        placed ?: return
        val layout = placed.layout
        val line = layout.getLineForOffset(anchor.offset)
        val top = placed.origin.y + layout.getLineTop(line)
        val bottom = placed.origin.y + layout.getLineBottom(line)
        val target = top + anchor.fractionIntoLine * (bottom - top)
        val firstPixel = ceil(top).toInt()
        val lastPixel = maxOf(firstPixel, ceil(bottom).toInt() - 1)
        try {
            listState.scrollToItem(itemIndex, target.toInt().coerceIn(firstPixel, lastPixel))
        } catch (e: CancellationException) {
            if (!currentCoroutineContext().isActive) throw e
        }
    }

    /** Records where block [blockIndex] was last laid out, replacing what was known of it. */
    internal fun place(
        blockIndex: Int,
        block: PlacedBlock,
    ) {
        placedBlocks[blockIndex] = block
    }

    /** Forgets block [blockIndex], unless it has since been placed with a layout other than [layout]. */
    internal fun remove(
        blockIndex: Int,
        layout: TextLayoutResult?,
    ) {
        if (placedBlocks[blockIndex]?.layout === layout) placedBlocks.remove(blockIndex)
    }
}

/** Keeps a [BibleTextLayoutState] measuring the chapter held by [blocksState] for as long as it is composed. */
@PlatformInternalApi
@Composable
public fun rememberBibleTextLayoutState(blocksState: BibleTextBlocksState): BibleTextLayoutState {
    val currentBlocksState = rememberUpdatedState(blocksState)
    return remember { BibleTextLayoutState(currentBlocksState) }
}

/**
 * The character starting the line at the top of the list, and how far into that line the list was scrolled, as a
 * fraction of the line's height so it carries over to a line of another height.
 */
private class ReadingAnchor(
    val blockIndex: Int,
    val text: String,
    val offset: Int,
    val fractionIntoLine: Float,
)

/**
 * A block as last laid out, with [origin] being where the text starts within its list item. [text] is the block's
 * own text, which identifies it; offsets into [layout] index the text it laid out, which verse indicators may pad.
 */
internal class PlacedBlock(
    val text: AnnotatedString,
    val layout: TextLayoutResult,
    val origin: Offset,
)

/** From the first to the last line of [references] in a block whose list item sits at [itemOffset]. */
private fun PlacedBlock.verticalSpanOf(
    references: Set<BibleReference>,
    itemOffset: Int,
): VerseVerticalSpan? {
    val ranges = layout.layoutInput.text.selectedCharacterRanges(references)
    if (ranges.isEmpty()) return null
    val blockTop = itemOffset + origin.y
    return VerseVerticalSpan(
        top = blockTop + ranges.minOf { layout.getLineTop(layout.getLineForOffset(it.first)) },
        bottom = blockTop + ranges.maxOf { layout.getLineBottom(layout.getLineForOffset(it.last)) },
    )
}

private fun PlacedBlock.boundsOf(reference: BibleReference): Rect? {
    val ranges = layout.layoutInput.text.selectedCharacterRanges(setOf(reference))
    if (ranges.isEmpty()) return null
    val first = ranges.minOf { it.first }
    val last = ranges.maxOf { it.last }
    val firstLine = layout.getLineForOffset(first)
    val lastLine = layout.getLineForOffset(last)
    val (left, right) =
        if (firstLine == lastLine) {
            val box = layout.getPathForRange(first, last + 1).getBounds()
            box.left to box.right
        } else {
            0f to layout.size.width.toFloat()
        }
    return Rect(left, layout.getLineTop(firstLine), right, layout.getLineBottom(lastLine)).translate(origin)
}
