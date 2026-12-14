package com.youversion.platform.ui.views.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackController
import java.util.UUID

/** The id of the enclosing [BibleCardAudioPlaybackScope], or `null` outside one. */
internal val LocalBibleCardAudioScopeId = staticCompositionLocalOf<String?> { null }

/**
 * Keeps [BibleCard] audio playing while its card scrolls offscreen.
 *
 * By default a [BibleCard] stops its audio when it leaves the composition, and a lazy list such as a `LazyColumn`
 * removes a card that scrolls out of view. Wrap the screen that holds the cards, outside the list's items, so the
 * playing card can scroll away without cutting the audio short. Playback stops when this scope leaves the
 * composition or its screen stops, as when the app goes to the background, and when the playing card's item is
 * removed from its lazy list.
 *
 * ```
 * BibleCardAudioPlaybackScope {
 *     LazyColumn {
 *         items(references) { reference ->
 *             BibleCard(reference = reference, audioOptions = BibleCardAudioOptions())
 *         }
 *     }
 * }
 * ```
 *
 * @param content The screen content holding the cards.
 */
@Composable
public fun BibleCardAudioPlaybackScope(content: @Composable () -> Unit) {
    val scopeId = remember { UUID.randomUUID().toString() }
    val playbackController = rememberBibleAudioPlaybackController()
    StopBibleAudioOnLeave { playbackController.stopScope(scopeId) }
    CompositionLocalProvider(LocalBibleCardAudioScopeId provides scopeId, content = content)
}

/** The playback controller that every card and scope in the app shares. */
@Composable
internal fun rememberBibleAudioPlaybackController(): BibleAudioPlaybackController {
    val context = LocalContext.current
    return remember(context) { BibleAudioPlaybackController.current(context) }
}

/** Calls [stop] when the caller leaves the composition and each time its screen stops. */
@Composable
internal fun StopBibleAudioOnLeave(stop: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentStop by rememberUpdatedState(stop)
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) currentStop()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            currentStop()
        }
    }
}
