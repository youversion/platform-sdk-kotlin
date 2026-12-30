package com.youversion.platform.reader.audio

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import com.youversion.platform.reader.components.rememberIsReducedMotion
import com.youversion.platform.ui.theme.readerColorScheme
import java.text.NumberFormat
import java.util.Locale
import com.youversion.platform.ui.R as UiR

/** The test tag of the three bars that show while audio plays. */
internal const val READER_AUDIO_PLAYING_BARS_TAG = "reader_audio_playing_bars"

private const val DISABLED_ALPHA = 0.38f
private const val PROGRESS_TRACK_ALPHA = 0.2f
private const val PROGRESS_ANIMATION_MILLISECONDS = 250
private const val MINIMUM_BAR_FRACTION = 0.3f
private val ProgressRingSize = 36.dp
private val ProgressStrokeWidth = 2.dp
private val RingIconSize = 20.dp
private val PlayingBarsSize = 14.dp
private val RestingBarFractions = listOf(0.5f, 1f, 0.7f)
private val BarCycleMilliseconds = listOf(420, 560, 480)

/**
 * The Play button of the reader's toolbars.
 *
 * With no audio drawer open it is a Play icon that calls [onClick]. While a drawer is open, a ring around the icon
 * shows how far playback is, and [onClick] collapses or expands the drawer. The icon is then three moving bars while
 * audio plays, which hold still with Reduce Motion on, or Play while it is paused.
 *
 * @param playButtonState Only `Enabled` can be pressed. `Disabled` is announced as loading. A `Hidden` button is one a
 *     toolbar is fading out, and looks disabled until it is gone.
 * @param progressFraction How far playback is, from `0f` to `1f`.
 * @param onTogglePlayback Plays or pauses, offered to TalkBack as an action of the button while a drawer is open.
 */
@Composable
internal fun ReaderAudioToolbarButton(
    playButtonState: PlayButtonState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDrawerActive: Boolean = false,
    isDrawerExpanded: Boolean = false,
    showsPause: Boolean = false,
    progressFraction: Float = 0f,
    onTogglePlayback: (() -> Unit)? = null,
) {
    val isEnabled = playButtonState == PlayButtonState.Enabled
    val showsProgress = isEnabled && isDrawerActive
    val label =
        stringResource(
            when {
                !showsProgress -> UiR.string.audio_play
                isDrawerExpanded -> UiR.string.audio_collapse_controls
                else -> UiR.string.audio_expand_controls
            },
        )
    val stateText =
        when {
            showsProgress -> percentText(progressFraction)
            playButtonState == PlayButtonState.Disabled -> stringResource(UiR.string.loading)
            else -> null
        }
    val toggleLabel = stringResource(if (showsPause) UiR.string.audio_pause else UiR.string.audio_play)
    val primaryColor = MaterialTheme.readerColorScheme.readerTextPrimaryColor
    val iconColor = if (isEnabled) primaryColor else primaryColor.copy(alpha = DISABLED_ALPHA)

    IconButton(
        onClick = onClick,
        enabled = isEnabled,
        modifier =
            modifier.semantics {
                contentDescription = label
                if (stateText != null) stateDescription = stateText
                if (showsProgress && onTogglePlayback != null) {
                    customActions =
                        listOf(
                            CustomAccessibilityAction(toggleLabel) {
                                onTogglePlayback()
                                true
                            },
                        )
                }
            },
    ) {
        if (showsProgress) {
            ProgressRing(progressFraction = progressFraction, color = iconColor) {
                if (showsPause) {
                    PlayingBars(color = iconColor)
                } else {
                    PlayIcon(color = iconColor, modifier = Modifier.size(RingIconSize))
                }
            }
        } else {
            PlayIcon(color = iconColor)
        }
    }
}

@Composable
private fun PlayIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = Icons.Filled.PlayArrow,
        contentDescription = null,
        tint = color,
        modifier = modifier,
    )
}

@Composable
private fun ProgressRing(
    progressFraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progress =
        animateFloatAsState(
            targetValue = progressFraction.coerceIn(0f, 1f),
            animationSpec =
                if (rememberIsReducedMotion()) {
                    snap()
                } else {
                    tween(PROGRESS_ANIMATION_MILLISECONDS, easing = LinearEasing)
                },
            label = "readerAudioProgress",
        )
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier.size(ProgressRingSize).drawBehind {
                drawRing(color = color.copy(alpha = PROGRESS_TRACK_ALPHA), sweepAngle = 360f)
                drawRing(color = color, sweepAngle = 360f * progress.value)
            },
    ) {
        content()
    }
}

private fun DrawScope.drawRing(
    color: Color,
    sweepAngle: Float,
) {
    val strokeWidth = ProgressStrokeWidth.toPx()
    drawArc(
        color = color,
        startAngle = -90f,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
        size = Size(size.width - strokeWidth, size.height - strokeWidth),
        style = Stroke(strokeWidth, cap = StrokeCap.Butt),
    )
}

@Composable
private fun PlayingBars(
    color: Color,
    modifier: Modifier = Modifier,
) {
    if (rememberIsReducedMotion()) {
        Bars(color = color, heightFraction = { RestingBarFractions[it] }, modifier = modifier)
    } else {
        MovingBars(color = color, modifier = modifier)
    }
}

@Composable
private fun MovingBars(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "readerAudioPlaying")
    val heightFractions =
        BarCycleMilliseconds.mapIndexed { index, cycleMilliseconds ->
            transition.animateFloat(
                initialValue = RestingBarFractions[index],
                targetValue = MINIMUM_BAR_FRACTION,
                animationSpec = infiniteRepeatable(tween(cycleMilliseconds), RepeatMode.Reverse),
                label = "readerAudioPlayingBar$index",
            )
        }
    Bars(color = color, heightFraction = { heightFractions[it].value }, modifier = modifier)
}

@Composable
private fun Bars(
    color: Color,
    heightFraction: (Int) -> Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.testTag(READER_AUDIO_PLAYING_BARS_TAG).size(PlayingBarsSize)) {
        val barWidth = size.width / (RestingBarFractions.size * 2 - 1)
        RestingBarFractions.indices.forEach { index ->
            val barHeight = size.height * heightFraction(index)
            drawRoundRect(
                color = color,
                topLeft = Offset(barWidth * 2 * index, (size.height - barHeight) / 2),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

@Composable
private fun percentText(fraction: Float): String {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
    return format.format(fraction.coerceIn(0f, 1f).toDouble())
}
