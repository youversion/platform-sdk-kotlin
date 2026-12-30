package com.youversion.platform.reader.components

import android.provider.Settings
import org.robolectric.RuntimeEnvironment

/** Turns the system's animations off, before the content under test is composed. */
internal fun turnOnReducedMotion() {
    Settings.Global.putFloat(
        RuntimeEnvironment.getApplication().contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        0f,
    )
}
