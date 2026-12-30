package com.youversion.platform.reader.audio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.reader.components.rememberIsReducedMotion
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.views.BibleTextLayoutState
import com.youversion.platform.ui.views.VerseVerticalSpan
import com.youversion.platform.ui.views.audio.BibleAudioVerse
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The test tag of the bar Read Along draws beside the narrated verse. */
internal const val READ_ALONG_BAR_TAG = "read_along_bar"

private const val BAR_MOVE_MILLIS = 250
private val BarWidth = 3.dp
private val BarGap = 13.dp
private val BarShape = RoundedCornerShape(1.5.dp)

/**
 * Read Along: marks the narrated [verse] with a bar in the text's leading margin, and scrolls [listState] to keep that
 * verse in view.
 *
 * Lay it over the chapter's list, at the list's size. It takes no touches, so the text below stays scrollable and
 * tappable. The bar follows the list as it scrolls and glides from one verse to the next. With Reduce Motion on, the
 * bar and the list jump instead. [ReadAlongScrollPolicy] decides when the list scrolls.
 *
 * A jump to a verse of the chapter stops the list following the narration, as scrolling away by hand does. The caller
 * keeps [isSuspended] for as long as the chapter's audio session lasts, so that a jump or a scroll made while the audio
 * is still loading counts once it arrives, and a recreated screen leaves the text where the reader put it. The list
 * still follows when the first narrated verse is in view as the audio arrives.
 *
 * @param verse The verse to mark, or `null` to mark none, which also ends the current session's scrolling.
 * @param seekCount How many times the listener has moved playback, as `ReaderLyricsViewModel.State.seekCount`.
 * @param chapterReference The chapter [listState] shows. Another chapter starts a new session.
 * @param isVersionRightToLeft Whether the Bible version reads right to left, which puts the bar on the right whatever
 *     the device's own direction is.
 * @param isDrawerExpanded Whether the audio drawer takes up room below the text.
 * @param horizontalMargin The list's margin on each side of the text.
 * @param leadingItemCount How many items [listState] has before the chapter's own.
 * @param isChapterLoaded Whether the chapter's text has finished loading, so a verse the list has not composed yet can
 *     be retried.
 * @param externalScrollTarget A verse the reader is jumping to, such as a search result, or `null` when none is pending.
 * @param isScrollPending Whether the reader is still placing [externalScrollTarget], during which Read Along does not
 *     scroll.
 * @param isSuspended Whether the reader already scrolled or jumped away from the narration in this session. It is read
 *     only when the list starts following a chapter, and changes after that go to [onSuspendedChange].
 * @param onSuspendedChange Called when the list stops following the narration and when it follows again. While [verse]
 *     is `null` every scroll the reader makes reports `true`, by touch or through an accessibility service, with or
 *     without an audio session, so the caller ignores it when there is none. A scroll that starts while
 *     [isScrollPending] is not reported.
 */
@Composable
internal fun ReadAlongOverlay(
    verse: BibleAudioVerse?,
    seekCount: Int,
    chapterReference: BibleReference,
    isVersionRightToLeft: Boolean,
    isDrawerExpanded: Boolean,
    horizontalMargin: Dp,
    listState: LazyListState,
    layoutState: BibleTextLayoutState,
    leadingItemCount: Int,
    isChapterLoaded: Boolean,
    externalScrollTarget: BibleReference?,
    isScrollPending: Boolean,
    isSuspended: Boolean,
    onSuspendedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = rememberIsReducedMotion()
    val isCurrentReducedMotion by rememberUpdatedState(isReducedMotion)
    val target =
        remember(listState, layoutState, leadingItemCount) {
            ReadAlongTarget(listState, layoutState, leadingItemCount)
        }
    val bar = remember(target) { ReadAlongBarState(target) }
    val hasVerse = verse != null
    val currentOnSuspendedChange by rememberUpdatedState(onSuspendedChange)
    val scrollPolicy =
        remember(target, chapterReference, hasVerse) {
            ReadAlongScrollPolicy(isInitiallySuspended = isSuspended) { currentOnSuspendedChange(it) }
        }
    val currentVerse by rememberUpdatedState(verse)
    val currentSeekCount by rememberUpdatedState(seekCount)
    val isCurrentDrawerExpanded by rememberUpdatedState(isDrawerExpanded)
    val isCurrentChapterLoaded by rememberUpdatedState(isChapterLoaded)
    val isCurrentScrollPending by rememberUpdatedState(isScrollPending)

    LaunchedEffect(bar, verse) { bar.moveTo(verse, isAnimated = !isReducedMotion) }

    LaunchedEffect(externalScrollTarget, chapterReference) {
        if (externalScrollTarget?.let(chapterReference::contains) == true) scrollPolicy.suspendFollowing()
    }

    LaunchedEffect(scrollPolicy) {
        if (!hasVerse) {
            target.collectReaderScrolls { if (!isCurrentScrollPending) currentOnSuspendedChange(true) }
            return@LaunchedEffect
        }
        target.follow(scrollPolicy, isAnimated = { !isCurrentReducedMotion }) {
            target.sample(
                currentVerse,
                currentSeekCount,
                isCurrentDrawerExpanded,
                isCurrentChapterLoaded,
                isCurrentScrollPending,
            )
        }
    }

    if (verse == null) return
    Box(modifier = modifier.clipToBounds()) {
        Box(
            modifier =
                Modifier
                    .layout { measurable, constraints ->
                        val span = bar.span
                        val placeable =
                            span?.let {
                                measurable.measure(Constraints.fixed(BarWidth.roundToPx(), it.height.roundToInt()))
                            }
                        val left =
                            readAlongBarLeftPx(
                                viewportWidthPx = constraints.maxWidth.toFloat(),
                                horizontalMarginPx = horizontalMargin.toPx(),
                                barGapPx = BarGap.toPx(),
                                barWidthPx = BarWidth.toPx(),
                                isVersionRightToLeft = isVersionRightToLeft,
                            )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable?.place(left.roundToInt(), span.top.roundToInt())
                        }
                    }.testTag(READ_ALONG_BAR_TAG)
                    .background(MaterialTheme.readerColorScheme.readerTextPrimaryColor, BarShape),
        )
    }
}

/**
 * The left edge of the Read Along bar in a viewport [viewportWidthPx] wide, whose text starts [horizontalMarginPx] from
 * each side. The bar sits [barGapPx] before the text's leading edge, so an indented paragraph does not move it.
 */
internal fun readAlongBarLeftPx(
    viewportWidthPx: Float,
    horizontalMarginPx: Float,
    barGapPx: Float,
    barWidthPx: Float,
    isVersionRightToLeft: Boolean,
): Float =
    if (isVersionRightToLeft) {
        viewportWidthPx - horizontalMarginPx + barGapPx
    } else {
        horizontalMarginPx - barGapPx - barWidthPx
    }

/** What decides whether to scroll to the narrated verse, read together at one moment. */
private data class ReadAlongSample(
    val verse: BibleAudioVerse?,
    val seekCount: Int,
    val isDrawerExpanded: Boolean,
    val viewportTop: Int,
    val viewportBottom: Int,
    val itemCount: Int,
    val span: VerseVerticalSpan?,
    val isScrollInProgress: Boolean,
    val isChapterLoaded: Boolean,
    val isScrollPending: Boolean,
) {
    val isVerseVisible: Boolean
        get() =
            span != null &&
                ReadAlongScrollPolicy.isSpanVisible(
                    spanTop = span.top,
                    spanBottom = span.bottom,
                    viewportTop = viewportTop.toFloat(),
                    viewportBottom = viewportBottom.toFloat(),
                )

    /**
     * Whether the narration moved to another verse since [previous], the drawer opened, or the chapter finished
     * loading.
     */
    fun hasNewTargetSince(previous: ReadAlongSample?): Boolean =
        previous == null ||
            verse != previous.verse ||
            (isDrawerExpanded && !previous.isDrawerExpanded) ||
            (isChapterLoaded && !previous.isChapterLoaded)

    /** Whether the room for the text changed since [previous], as it does on each frame of the drawer sliding up. */
    fun hasNewViewportSince(previous: ReadAlongSample?): Boolean =
        previous != null && (viewportTop != previous.viewportTop || viewportBottom != previous.viewportBottom)
}

/** The chapter's list, as the place Read Along finds a verse and scrolls to it. */
@Stable
private class ReadAlongTarget(
    private val listState: LazyListState,
    private val layoutState: BibleTextLayoutState,
    private val leadingItemCount: Int,
) {
    /** Where [verse] is, measured from the top of the list's viewport, or `null` when it is off screen. */
    fun spanOf(verse: BibleAudioVerse?): VerseVerticalSpan? {
        val viewportTop = listState.layoutInfo.viewportStartOffset
        return listSpanOf(verse)?.let { VerseVerticalSpan(it.top - viewportTop, it.bottom - viewportTop) }
    }

    /** Reads the state [follow] acts on. */
    fun sample(
        verse: BibleAudioVerse?,
        seekCount: Int,
        isDrawerExpanded: Boolean,
        isChapterLoaded: Boolean,
        isScrollPending: Boolean,
    ): ReadAlongSample {
        val layoutInfo = listState.layoutInfo
        return ReadAlongSample(
            verse = verse,
            seekCount = seekCount,
            isDrawerExpanded = isDrawerExpanded,
            viewportTop = layoutInfo.viewportStartOffset,
            viewportBottom = layoutInfo.viewportEndOffset,
            itemCount = layoutInfo.totalItemsCount,
            span = listSpanOf(verse),
            isScrollInProgress = listState.isScrollInProgress,
            isChapterLoaded = isChapterLoaded,
            isScrollPending = isScrollPending,
        )
    }

    /**
     * Scrolls to the narrated verse whenever [policy] asks for it, until cancelled.
     *
     * A target waits while the chapter has no block for it, since the audio can be ready before the text. A scroll of
     * its own never counts as the reader scrolling, and the drawer sliding up does not restart one under way.
     */
    suspend fun follow(
        policy: ReadAlongScrollPolicy,
        isAnimated: () -> Boolean,
        sample: () -> ReadAlongSample,
    ) {
        coroutineScope {
            launch { reportDrags(policy) }
            var previous: ReadAlongSample? = null
            var isTargetPending = false
            var revealJob: Job? = null
            snapshotFlow(sample).collect { current ->
                if (current.isScrollPending) {
                    revealJob?.cancel()
                    previous = current
                    return@collect
                }
                val isAutoScrolling = revealJob?.isActive == true
                val isNewTarget =
                    current.hasNewTargetSince(previous) ||
                        (!isAutoScrolling && current.hasNewViewportSince(previous))
                previous = current
                val shouldReveal =
                    policy.shouldReveal(
                        isVisible = current.isVerseVisible,
                        hasChangedTarget = isTargetPending || isNewTarget,
                        seekCount = current.seekCount,
                        isScrolling = current.isScrollInProgress && !isAutoScrolling,
                    )
                isTargetPending = isTargetPending && !current.isVerseVisible && !shouldReveal
                if (shouldReveal) {
                    revealJob?.cancel()
                    revealJob = launch { isTargetPending = !reveal(current.verse, isAnimated()) }
                }
            }
        }
    }

    /**
     * Calls [onReaderScroll] each time the reader starts scrolling the text, whether by touch, mouse wheel, keyboard, or
     * an accessibility service, until cancelled. A jump the screen makes, such as to a search result or to keep the
     * reader's place after a restyle, takes no time and so is not reported. Use it only while [follow] is not running.
     */
    suspend fun collectReaderScrolls(onReaderScroll: () -> Unit) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { it }
            .collect { onReaderScroll() }
    }

    private fun listSpanOf(verse: BibleAudioVerse?): VerseVerticalSpan? =
        verse?.let { layoutState.verseVerticalSpanInViewport(listState, it.references, leadingItemCount) }

    private suspend fun reportDrags(policy: ReadAlongScrollPolicy) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> policy.onUserDragStarted()
                is DragInteraction.Stop, is DragInteraction.Cancel -> policy.onUserDragEnded()
            }
        }
    }

    /** Scrolls to the first reference of [verse] the chapter shows. Returns `false` when it shows none of them. */
    private suspend fun reveal(
        verse: BibleAudioVerse?,
        isAnimated: Boolean,
    ): Boolean =
        verse?.references.orEmpty().any {
            layoutState.revealVerse(listState, it, leadingItemCount, isAnimated)
        }
}

/**
 * The bar's place: the narrated verse's own, plus what is left of the glide from the verse before it. Keeping the glide
 * as a distance from the verse lets the bar move with the text while both are moving.
 */
@Stable
private class ReadAlongBarState(
    private val target: ReadAlongTarget,
) {
    private var verse by mutableStateOf<BibleAudioVerse?>(null)
    private val topDelta = Animatable(0f)
    private val bottomDelta = Animatable(0f)

    /** Where to draw the bar, measured from the top of the list's viewport, or `null` when its verse is off screen. */
    val span: VerseVerticalSpan?
        get() =
            target.spanOf(verse)?.let {
                VerseVerticalSpan(top = it.top + topDelta.value, bottom = it.bottom + bottomDelta.value)
            }

    /**
     * Moves the bar to [verse], gliding from where it is drawn now when [isAnimated]. It appears in place when either
     * verse is off screen.
     */
    suspend fun moveTo(
        verse: BibleAudioVerse?,
        isAnimated: Boolean,
    ) {
        val from = span.takeIf { isAnimated }
        val to = target.spanOf(verse)
        topDelta.snapTo(if (from != null && to != null) from.top - to.top else 0f)
        bottomDelta.snapTo(if (from != null && to != null) from.bottom - to.bottom else 0f)
        this.verse = verse
        coroutineScope {
            val animationSpec = tween<Float>(BAR_MOVE_MILLIS, easing = FastOutSlowInEasing)
            launch { topDelta.animateTo(0f, animationSpec) }
            launch { bottomDelta.animateTo(0f, animationSpec) }
        }
    }
}
