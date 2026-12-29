package com.youversion.platform.reader.components

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import co.touchlab.kermit.Logger

/** Whether the system's animator duration scale turns animations off. */
@Composable
internal fun rememberIsReducedMotion(): Boolean {
    val context = LocalContext.current
    var isReducedMotion by remember(context) { mutableStateOf(isReducedMotion(context.contentResolver)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    isReducedMotion = isReducedMotion(resolver)
                }
            }
        try {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        } catch (e: RuntimeException) {
            Logger.w("Could not observe animator duration scale", e)
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: RuntimeException) {
            }
        }
    }
    return isReducedMotion
}

/** Reads whether [resolver] reports animations turned off. A missing or unreadable scale leaves animations on. */
private fun isReducedMotion(resolver: ContentResolver): Boolean =
    try {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: RuntimeException) {
        false
    }
