package com.youversion.platform.reader.sheets

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.youversion.platform.ui.theme.readerColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How far, in dp, an open row slides; the Delete button is centered in this space. */
internal const val SWIPE_ACTION_WIDTH = 70f
private const val SWIPE_FLING_VELOCITY = 500f
private const val RUBBER_BAND_LIMIT = 50f
private const val RUBBER_BAND_STIFFNESS = 0.55f
private const val OVERDRAG_SCALE_PER_DP = 1f / 180f

private val RowSpring = spring<Float>(dampingRatio = 0.859f, stiffness = 247f)
private val ButtonSpring = spring<Float>(dampingRatio = 0.7f, stiffness = 400f)
private val DeleteButtonSize = 50.dp
private val DeleteLabelGap = 4.dp
private val DeleteLabelLineHeight = 16.sp

/**
 * The row's offset in dp while dragging, from the offset [start] where the drag began and the drag's [translation].
 * [direction] is the sign of a swipe toward the reading start: -1 (leftward) left to right, 1 right to left. Dragging
 * back past rest stays at 0, and dragging past [SWIPE_ACTION_WIDTH] stretches less and less, like a rubber band.
 */
internal fun swipeDragOffset(
    start: Float,
    translation: Float,
    direction: Float,
): Float {
    val raw = (start + translation) * direction
    if (raw <= 0f) return 0f
    val excess = raw - SWIPE_ACTION_WIDTH
    val travel =
        if (excess <= 0f) {
            raw
        } else {
            SWIPE_ACTION_WIDTH +
                (1f - 1f / (excess * RUBBER_BAND_STIFFNESS / RUBBER_BAND_LIMIT + 1f)) * RUBBER_BAND_LIMIT
        }
    return direction * travel
}

/**
 * Where the row settles once released at [offset] with [velocity] in dp per second: open when flung toward the
 * reading start faster than 500dp/s, closed when flung back as fast, and otherwise open past half the open width.
 */
internal fun swipeRestOffset(
    offset: Float,
    velocity: Float,
    direction: Float,
): Float {
    val toward = velocity * direction
    val isOpen =
        toward > SWIPE_FLING_VELOCITY ||
            (toward >= -SWIPE_FLING_VELOCITY && offset * direction > SWIPE_ACTION_WIDTH / 2f)
    return if (isOpen) direction * SWIPE_ACTION_WIDTH else 0f
}

/**
 * The row's offset in dp at [value] along its spring to rest: [value] itself, but 0 where the spring would swing past
 * rest away from the reading start, the sign of [direction], so a row flung closed stops at rest.
 */
internal fun swipeSpringOffset(
    value: Float,
    direction: Float,
): Float = if (value * direction < 0f) 0f else value

/**
 * The Delete button's scale for a row slid [travel] dp: 0 up to half the open width, growing to 1 once open, and a
 * little more on overdrag.
 */
internal fun swipeActionScale(travel: Float): Float {
    val half = SWIPE_ACTION_WIDTH / 2f
    return when {
        travel <= half -> 0f
        travel <= SWIPE_ACTION_WIDTH -> (travel - half) / half
        else -> 1f + (travel - SWIPE_ACTION_WIDTH) * OVERDRAG_SCALE_PER_DP
    }
}

/** How far, in dp, the Delete button shifts inward from its open position, to stay centered on overdrag. */
internal fun swipeActionShift(travel: Float): Float = max(0f, (travel - SWIPE_ACTION_WIDTH) / 2f)

/**
 * The center of the Delete button in a row [rowHeight] tall that shows from [visibleTop] to [visibleBottom]: the middle
 * of the part that shows, moved up, though not past the row's middle, where the label below it, [labelHeight] tall,
 * would leave the row. Showing the button comes before keeping the label in the row, and the button leaves the row only
 * when the row is shorter than it.
 */
internal fun swipeActionCenter(
    rowHeight: Dp,
    visibleTop: Dp,
    visibleBottom: Dp,
    labelHeight: Dp,
): Dp {
    val rowCenter = rowHeight / 2
    val buttonRadius = DeleteButtonSize / 2
    return ((visibleTop + visibleBottom) / 2)
        .coerceAtMost(max(rowCenter, rowHeight - buttonRadius - DeleteLabelGap - labelHeight))
        .coerceAtLeast(visibleTop + buttonRadius)
        .coerceIn(min(rowCenter, buttonRadius), max(rowCenter, rowHeight - buttonRadius))
}

/**
 * Moves the Delete button from the center of its row to its [swipeActionCenter] in the part of the row that the list
 * and the window show, placing it again, without recomposing, as that part changes. While [isActionVisible] is false,
 * it stays at the row's center, so scrolling does not place a closed row's button again. It is also there while a
 * parent asks for the row's baseline, when the row has no coordinates yet.
 */
internal fun Modifier.centeredOnVisiblePart(isActionVisible: () -> Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            val rowCoordinates = if (isActionVisible()) coordinates else null
            val offsetFromCenter =
                rowCoordinates?.let {
                    val visibleBounds = it.localBoundingBoxOf(it.findRootCoordinates())
                    val rowHeight = placeable.height.toDp()
                    val center =
                        swipeActionCenter(
                            rowHeight = rowHeight,
                            visibleTop = max(0.dp, visibleBounds.top.toDp()),
                            visibleBottom = min(rowHeight, visibleBounds.bottom.toDp()),
                            labelHeight = DeleteLabelLineHeight.toDp(),
                        )
                    center - rowHeight / 2
                } ?: 0.dp
            placeable.place(0, offsetFromCenter.roundToPx())
        }
    }

/**
 * [content] that slides toward the reading start when swiped, revealing a round Delete button over [label] in the
 * space it leaves. The button is centered on the part of the row that shows, so it stays in reach on a row taller than
 * the screen, as [swipeActionCenter] places it; the label hangs below it without adding to the row's height. Released,
 * the row settles open or closed as [swipeRestOffset] decides, and stays open, through the delete confirmation, until
 * it is tapped, which only closes it, or [isKeptOpen] turns false, as it does when another row is swiped, the list
 * scrolls or the confirmation is cancelled. A drag during which [isKeptOpen] or [isEnabled] turns false settles
 * closed, and a change of layout direction closes the row at once. [onSwipeStart] reports each new swipe, and the
 * button calls [onDelete]. Both work only while [isEnabled]. The button is hidden from accessibility services, which
 * delete through the row's own action.
 */
@Composable
internal fun SwipeToDeleteRow(
    label: String,
    isEnabled: Boolean,
    isKeptOpen: Boolean,
    onSwipeStart: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val scope = rememberCoroutineScope()
    val row = remember(direction) { SwipeRow(scope, direction) }
    val isCurrentlyEnabled by rememberUpdatedState(isEnabled)
    LaunchedEffect(row, isKeptOpen) {
        if (!isKeptOpen) row.close()
    }
    val targetScale by remember(row) { derivedStateOf { swipeActionScale(row.offset * direction) } }
    val buttonScale by animateFloatAsState(targetScale, ButtonSpring, label = "swipe_delete_scale")
    val buttonAlpha by animateFloatAsState(min(targetScale, 1f), ButtonSpring, label = "swipe_delete_alpha")
    val dragState = rememberDraggableState { delta -> row.drag(delta / density) }
    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier.matchParentSize().centeredOnVisiblePart { buttonAlpha != 0f },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .width(SWIPE_ACTION_WIDTH.dp)
                        .graphicsLayer {
                            scaleX = buttonScale
                            scaleY = buttonScale
                            alpha = buttonAlpha.coerceIn(0f, 1f)
                            translationX = direction * swipeActionShift(row.offset * direction) * density
                        },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .requiredSize(DeleteButtonSize)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error)
                            .clickable(enabled = isEnabled && row.isOpen, onClick = onDelete)
                            .semantics { hideFromAccessibility() }
                            .testTag("saved_note_delete_action"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(24.dp),
                    )
                }
                BasicText(
                    text = label,
                    style =
                        TextStyle(
                            color = MaterialTheme.readerColorScheme.readerTextMutedColor,
                            fontSize = 12.sp,
                            lineHeight = DeleteLabelLineHeight,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 12.sp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .layout { measurable, constraints ->
                                val placeable =
                                    measurable.measure(
                                        constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
                                    )
                                layout(placeable.width, 0) {
                                    placeable.place(0, (DeleteButtonSize / 2 + DeleteLabelGap).roundToPx())
                                }
                            }.semantics { hideFromAccessibility() },
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .absoluteOffset { IntOffset((row.offset * density).roundToInt(), 0) }
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        enabled = isEnabled,
                        onDragStarted = {
                            row.startDrag()
                            onSwipeStart()
                        },
                        onDragStopped = { velocity -> row.release(velocity / density, isCurrentlyEnabled) },
                    ),
        ) {
            content()
            if (row.isOpen) {
                Box(
                    modifier =
                        Modifier
                            .matchParentSize()
                            .pointerInput(row) { detectTapGestures { row.close() } }
                            .testTag("saved_note_swipe_close"),
                )
            }
        }
    }
}

/**
 * A row's swipe toward the reading start, the sign of [direction]: its [offset] in dp and whether it [isOpen]. A drag
 * moves it at once by the drag's own math, so the release settles from where the finger left it; a release or a close
 * then springs it to rest on [scope], never past closed as [swipeSpringOffset] holds it, and the next drag stops that
 * spring before it moves the row again. A row already closed at rest does not spring, however fast it was flicked.
 */
private class SwipeRow(
    private val scope: CoroutineScope,
    private val direction: Float,
) {
    var offset by mutableFloatStateOf(0f)
        private set
    var isOpen by mutableStateOf(false)
        private set
    private var isDragging = false
    private var isClosedOnRelease = false
    private var dragStart = 0f
    private var translation = 0f
    private var settling: Job? = null

    /** Starts a drag from where the row is, stopping any spring under way. */
    fun startDrag() {
        settling?.cancel()
        isDragging = true
        isClosedOnRelease = false
        dragStart = offset
        translation = 0f
    }

    /** Moves the row by [delta] dp of drag, as [swipeDragOffset] stretches it. */
    fun drag(delta: Float) {
        if (!isDragging) return
        translation += delta
        offset = swipeDragOffset(dragStart, translation, direction)
    }

    /**
     * Ends the drag at [velocity] dp per second, settling as [swipeRestOffset] decides, or closed when the row was
     * closed during the drag or is no longer [isEnabled].
     */
    fun release(
        velocity: Float,
        isEnabled: Boolean,
    ) {
        if (!isDragging) return
        isDragging = false
        val rest = if (isEnabled && !isClosedOnRelease) swipeRestOffset(offset, velocity, direction) else 0f
        settle(rest, velocity)
    }

    /** Closes the row, or, during a drag, has it settle closed once released. */
    fun close() {
        isOpen = false
        if (isDragging) isClosedOnRelease = true else settle(0f, 0f)
    }

    private fun settle(
        target: Float,
        velocity: Float,
    ) {
        settling?.cancel()
        isOpen = target != 0f
        if (target == 0f && offset == 0f) return
        settling =
            scope.launch {
                animate(offset, target, velocity, RowSpring) { value, _ ->
                    offset = swipeSpringOffset(value, direction)
                }
            }
    }
}
