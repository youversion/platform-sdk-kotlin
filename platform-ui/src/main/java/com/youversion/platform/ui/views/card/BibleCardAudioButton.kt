package com.youversion.platform.ui.views.card

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import com.youversion.platform.ui.R
import com.youversion.platform.ui.icons.AudioPauseIcon
import com.youversion.platform.ui.icons.AudioPlayIcon
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import java.text.NumberFormat
import java.util.Locale

/** Whether animations are off. `null`, the default, follows the system's animator duration scale. */
internal val LocalReduceMotion = compositionLocalOf<Boolean?> { null }

/** The test tag of the [BibleCardAudioButton]. */
internal const val BIBLE_CARD_AUDIO_BUTTON_TAG = "bible_card_audio_button"

private val ProgressStrokeWidth = 2.dp
private val IconSize = 24.dp
private val MinimumTouchTargetSize = 48.dp
private val DefaultProgressColor = Color(0xFFF23B22)
private val LightProgressTrackColor = Color(0xFFE0DEDE)
private val DarkProgressTrackColor = Color(0xFF4F4D4D)
private const val PROGRESS_ANIMATION_MILLISECONDS = 250

/**
 * The circular Play and Pause button of a [BibleCard], styled like the version picker unless [audioOptions] says
 * otherwise.
 *
 * Its touch target is at least 48dp, and the circle sits at its end, so it lines up with the controls after it.
 *
 * @param showsPause Whether the card's audio is playing or about to, so the button shows Pause.
 * @param progress How far through the passage playback is, from `0` to `1`, or `null` to hide the progress ring.
 * @param audioOptions The card's colors.
 * @param onClick Called when the button is tapped.
 * @param diameter The circle's diameter, matching the version picker's height.
 */
@Composable
internal fun BibleCardAudioButton(
    showsPause: Boolean,
    progress: Float?,
    audioOptions: BibleCardAudioOptions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = ButtonDefaults.MinHeight,
) {
    BibleReaderMaterialTheme {
        val backgroundColor = audioOptions.buttonBackgroundColor ?: BibleReaderTheme.colorScheme.buttonSecondary
        val foregroundColor =
            audioOptions.buttonForegroundColor
                ?: if (audioOptions.buttonBackgroundColor !=
                    null
                ) {
                    Color.White
                } else {
                    BibleReaderTheme.colorScheme.textPrimary
                }
        val progressColor = audioOptions.progressColor ?: DefaultProgressColor
        val progressTrackColor =
            audioOptions.progressTrackColor
                ?: if (MaterialTheme.readerColorScheme.isDark) DarkProgressTrackColor else LightProgressTrackColor
        val animatedProgress by animateFloatAsState(
            targetValue = progress ?: 0f,
            animationSpec =
                if (isReduceMotionEnabled()) {
                    snap()
                } else {
                    tween(
                        PROGRESS_ANIMATION_MILLISECONDS,
                        easing = LinearEasing,
                    )
                },
            label = "BibleCardAudioProgress",
        )
        val actionLabel = stringResource(if (showsPause) R.string.audio_pause else R.string.audio_play)
        val progressLabel =
            progress?.let { listOf(stringResource(R.string.audio_progress), percentText(it)).joinToString(" ") }
        val interactionSource = remember { MutableInteractionSource() }

        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier =
                modifier
                    .sizeIn(minWidth = MinimumTouchTargetSize, minHeight = MinimumTouchTargetSize)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    ).semantics {
                        contentDescription = actionLabel
                        progressLabel?.let { stateDescription = it }
                    }.testTag(BIBLE_CARD_AUDIO_BUTTON_TAG),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(diameter)
                        .clip(CircleShape)
                        .background(backgroundColor)
                        .indication(interactionSource, ripple())
                        .drawWithContent {
                            drawContent()
                            if (progress != null) {
                                val strokeWidth = ProgressStrokeWidth.toPx()
                                val inset = strokeWidth / 2
                                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                                drawArc(
                                    color = progressTrackColor,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(strokeWidth),
                                )
                                drawArc(
                                    color = progressColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * animatedProgress,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(strokeWidth),
                                )
                            }
                        },
            ) {
                Icon(
                    imageVector = if (showsPause) AudioPauseIcon else AudioPlayIcon,
                    contentDescription = null,
                    tint = foregroundColor,
                    modifier = Modifier.size(IconSize),
                )
            }
        }
    }
}

@Composable
private fun isReduceMotionEnabled(): Boolean {
    val context = LocalContext.current
    val isSystemReduceMotionEnabled =
        remember(context) {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }
    return LocalReduceMotion.current ?: isSystemReduceMotionEnabled
}

@Composable
private fun percentText(progress: Float): String {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    return NumberFormat.getPercentInstance(locale).format(progress.toDouble())
}
