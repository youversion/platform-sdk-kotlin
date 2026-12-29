package com.youversion.platform.reader.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.youversion.platform.reader.audio.ReaderLyricsViewModel.Action
import com.youversion.platform.ui.theme.readerColorScheme
import kotlin.math.abs
import com.youversion.platform.ui.R as UiR

/** The test tag of the audio drawer. */
internal const val READER_AUDIO_DRAWER_TAG = "reader_audio_drawer"

private const val HANDLE_ALPHA = 0.4f
private const val SHADOW_ALPHA = 0.25f
private val DrawerShape = RoundedCornerShape(24.dp)
private val CollapseSwipeThreshold = 40.dp

/**
 * The reader's audio drawer: the controls for the chapter's audio in a card that sits below the chapter's text.
 *
 * It is not modal, so the text above it keeps scrolling. The close button and a downward swipe on the card both
 * collapse it and leave playback as it is. The scrubber's own drags never collapse it. In less height than its controls
 * need, the card scrolls, and a swipe collapses it only when it starts with the card scrolled to the top. It draws
 * nothing unless [state] has `isDrawerActive == true`, and the caller decides when a collapsed drawer leaves the screen.
 */
@Composable
internal fun ReaderAudioDrawer(
    state: ReaderLyricsViewModel.State,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.isDrawerActive) return
    val readerColors = MaterialTheme.readerColorScheme
    val recording = state.recording
    val currentOnAction by rememberUpdatedState(onAction)
    var drawerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var scrubberCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val scrollState = rememberScrollState()

    Column(
        modifier =
            modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .dropShadow(DrawerShape) {
                    radius = 48f
                    color = readerColors.dropShadowColor.copy(alpha = SHADOW_ALPHA)
                }.clip(DrawerShape)
                .background(readerColors.readerCanvasPrimaryColor)
                .testTag(READER_AUDIO_DRAWER_TAG)
                .onGloballyPositioned { drawerCoordinates = it }
                .pointerInput(Unit) {
                    detectCollapseSwipe(
                        canCollapse = { scrollState.value == 0 },
                        scrubberBounds = { boundsWithin(drawerCoordinates, scrubberCoordinates) },
                        onCollapse = { currentOnAction(Action.Back) },
                    )
                }.fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .padding(vertical = 4.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(readerColors.readerTextPrimaryColor.copy(alpha = HANDLE_ALPHA), CircleShape),
        )
        if (state.isAudioLookupFailed) {
            Text(
                text = stringResource(UiR.string.generic_request_error_body),
                style = MaterialTheme.typography.bodyMedium,
                color = readerColors.readerTextPrimaryColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(8.dp),
            )
        }
        AudioScrubber(
            progressFraction = state.progressFraction,
            isEnabled = state.isVerseStepEnabled,
            scrubberKey = recording,
            onSeek = { onAction(Action.Seek(it)) },
            modifier = Modifier.onGloballyPositioned { scrubberCoordinates = it },
        )
        AudioTransportRow(state = state, onAction = onAction)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (state.showsNarratorButton) NarratorButton(choices = state.narratorChoices, onAction = onAction)
            if (state.isWholeChapter) SleepTimerButton(choices = state.sleepTimerChoices, onAction = onAction)
            if (state.showsAttributionButton && recording != null) AttributionButton(recording = recording)
            CollapseControlsButton(onAction = onAction)
        }
    }
}

/**
 * Whether a drag that started at [startOffset] and has moved by [dragDelta] collapses the drawer: it moved down by at
 * least [thresholdPx], more down than sideways, and did not start on the scrubber.
 *
 * @param scrubberBounds Where the scrubber is, in the same coordinates as [startOffset].
 */
internal fun shouldCollapseDrawer(
    startOffset: Offset,
    dragDelta: Offset,
    scrubberBounds: Rect,
    thresholdPx: Float,
): Boolean =
    !scrubberBounds.contains(startOffset) &&
        dragDelta.y >= thresholdPx &&
        dragDelta.y > abs(dragDelta.x)

/**
 * Calls [onCollapse] once for each drag that [shouldCollapseDrawer] accepts, out of those that start while
 * [canCollapse] returns `true`.
 *
 * It watches the first finger before the drawer's controls do and consumes the movement that collapses the drawer, so a
 * swipe that starts on a button does not also press it.
 */
private suspend fun PointerInputScope.detectCollapseSwipe(
    canCollapse: () -> Boolean,
    scrubberBounds: () -> Rect,
    onCollapse: () -> Unit,
) {
    val thresholdPx = CollapseSwipeThreshold.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!canCollapse()) return@awaitEachGesture
        val startBounds = scrubberBounds()
        while (true) {
            val change =
                awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (shouldCollapseDrawer(down.position, change.position - down.position, startBounds, thresholdPx)) {
                change.consume()
                onCollapse()
                break
            }
        }
    }
}

/** Where [child] is within [parent], or an empty [Rect] while either is not laid out. */
private fun boundsWithin(
    parent: LayoutCoordinates?,
    child: LayoutCoordinates?,
): Rect =
    if (parent?.isAttached == true && child?.isAttached == true) {
        parent.localBoundingBoxOf(child, clipBounds = false)
    } else {
        Rect.Zero
    }
