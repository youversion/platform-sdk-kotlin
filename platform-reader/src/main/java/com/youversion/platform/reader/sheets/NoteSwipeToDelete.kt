package com.youversion.platform.reader.sheets

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.ui.theme.readerColorScheme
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
private const val NOTE_SHEET_MOTION_MILLIS = 200

/** The notes sheet's ease-out, for what enters or answers a touch. */
internal val NoteSheetEasing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

private val RowSpring = spring<Float>(dampingRatio = 0.859f, stiffness = 247f)
private val ButtonSpring = spring<Float>(dampingRatio = 0.7f, stiffness = 400f)
private val DeleteButtonSize = 50.dp

/** The notes sheet's 200ms ease-out, for view changes and saved notes leaving the list. */
internal fun <T> noteSheetTween(): FiniteAnimationSpec<T> =
    tween(durationMillis = NOTE_SHEET_MOTION_MILLIS, easing = NoteSheetEasing)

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
 * [content] that slides toward the reading start when swiped, revealing a round Delete button over [label] in the
 * space it leaves. Released, it settles open or closed as [swipeRestOffset] decides, and stays open until its button
 * is tapped, the row is tapped, which only closes it, or [isKeptOpen] turns false, as it does when another row is
 * swiped or the list scrolls. [onSwipeStart] reports each new swipe, and the button calls [onDelete]. Both work only
 * while [isEnabled]. The button is hidden from accessibility services, which delete through the row's own action.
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
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var dragStart by remember { mutableFloatStateOf(0f) }
    var translation by remember { mutableFloatStateOf(0f) }
    var isOpen by remember { mutableStateOf(false) }
    val close = {
        isOpen = false
        scope.launch { offset.animateTo(0f, RowSpring) }
    }
    LaunchedEffect(isKeptOpen) {
        if (!isKeptOpen) close()
    }
    val targetScale by remember(direction) { derivedStateOf { swipeActionScale(offset.value * direction) } }
    val buttonScale by animateFloatAsState(targetScale, ButtonSpring, label = "swipe_delete_scale")
    val buttonAlpha by animateFloatAsState(min(targetScale, 1f), ButtonSpring, label = "swipe_delete_alpha")
    val dragState =
        rememberDraggableState { delta ->
            translation += delta / density
            scope.launch { offset.snapTo(swipeDragOffset(dragStart, translation, direction)) }
        }
    Box(modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(SWIPE_ACTION_WIDTH.dp)
                    .graphicsLayer {
                        scaleX = buttonScale
                        scaleY = buttonScale
                        alpha = buttonAlpha.coerceIn(0f, 1f)
                        translationX = direction * swipeActionShift(offset.value * direction) * density
                    },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(DeleteButtonSize)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error)
                        .clickable(enabled = isEnabled && isOpen, onClick = onDelete)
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
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                    ),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 12.sp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .semantics { hideFromAccessibility() },
            )
        }
        Box(
            modifier =
                Modifier
                    .absoluteOffset { IntOffset((offset.value * density).roundToInt(), 0) }
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        enabled = isEnabled,
                        onDragStarted = {
                            offset.stop()
                            dragStart = offset.value
                            translation = 0f
                            onSwipeStart()
                        },
                        onDragStopped = { velocity ->
                            val rest = swipeRestOffset(offset.value, velocity / density, direction)
                            isOpen = rest != 0f
                            offset.animateTo(rest, RowSpring, initialVelocity = velocity / density)
                        },
                    ),
        ) {
            content()
            if (isOpen) {
                Box(
                    modifier =
                        Modifier
                            .matchParentSize()
                            .pointerInput(Unit) { detectTapGestures { close() } }
                            .testTag("saved_note_swipe_close"),
                )
            }
        }
    }
}
