package com.youversion.platform.reader.sheets

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

private const val NOTE_SHEET_MOTION_MILLIS = 200

/** The notes sheet's ease-out, for what enters or answers a touch. */
internal val NoteSheetEasing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** The notes sheet's 200ms ease-out, for view changes and saved notes leaving the list. */
internal fun <T> noteSheetTween(): FiniteAnimationSpec<T> =
    tween(durationMillis = NOTE_SHEET_MOTION_MILLIS, easing = NoteSheetEasing)

/**
 * How the sheet changes views: the incoming view fades in as the outgoing one disappears at once, so the two never
 * show through each other, and the sheet's height eases to the incoming view's.
 */
internal fun noteSheetViewTransform(): ContentTransform =
    ContentTransform(
        targetContentEnter = fadeIn(noteSheetTween()),
        initialContentExit = fadeOut(snap()),
        sizeTransform = SizeTransform { _, _ -> noteSheetTween() },
    )

/**
 * Hides a view of the sheet as soon as [scope] stops targeting it. A view left part way into its entry would otherwise
 * fade out on the transition's own spring rather than [noteSheetViewTransform]'s immediate exit.
 */
internal fun Modifier.hiddenOnceLeaving(scope: AnimatedVisibilityScope): Modifier =
    graphicsLayer { alpha = if (scope.transition.targetState == EnterExitState.Visible) 1f else 0f }
