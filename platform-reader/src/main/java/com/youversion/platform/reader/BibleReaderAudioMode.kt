package com.youversion.platform.reader

import androidx.compose.runtime.Immutable

/**
 * How [BibleReader] presents a chapter's Audio Bible once the reader presses Play: [Lyrics] or [Drawer].
 *
 * Both offer the same playback controls, narrators, sleep timer, and chapter navigation. An overload of [BibleReader]
 * without an `audioMode` uses [Lyrics].
 */
@Immutable
public class BibleReaderAudioMode private constructor(
    private val name: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleReaderAudioMode) return false
        return name == other.name
    }

    override fun hashCode(): Int = name.hashCode()

    override fun toString(): String = "BibleReaderAudioMode(name=$name)"

    /** The audio modes [BibleReader] offers. */
    public companion object {
        /** Opens the focused Lyrics view, which shows the narrated verse or verse range over the playback controls. */
        public val Lyrics: BibleReaderAudioMode = BibleReaderAudioMode("Lyrics")

        /**
         * Keeps the full chapter visible in the reader, opens the playback controls in a bottom drawer that collapses
         * while audio plays on, and marks the narrated verse with Read Along.
         */
        public val Drawer: BibleReaderAudioMode = BibleReaderAudioMode("Drawer")
    }
}
