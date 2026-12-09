package com.youversion.platform.core.audiobibles.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class AudioBibleModelTests {
    private fun recording(
        copyright: String? = "Example Audio Credit",
        organizationId: String? = "84069737-b409-40cc-95d5-c819edbe9a05",
    ) = AudioBible(
        id = "opaque.recording",
        title = "Example Audio Bible",
        isDramatized = true,
        hasTimings = true,
        copyright = copyright,
        organizationId = organizationId,
        bibleIds = listOf(111, 222),
        languageTag = "en",
    )

    private fun source() = AudioBiblePlaybackSource(url = "https://media.example.test/a.mp3", format = "mp3")

    private fun timing(startMilliseconds: Int = 0) =
        AudioBibleTiming(
            passageId = "JHN.3.16",
            startMilliseconds = startMilliseconds,
            endMilliseconds = 1000,
        )

    private fun chapter(timings: List<AudioBibleTiming>? = listOf(timing())) =
        AudioBibleChapter(
            id = "3",
            passageId = "JHN.3",
            durationMilliseconds = 279300,
            playbackSources = listOf(source()),
            timings = timings,
        )

    @Test
    fun `test equal audio models hash alike and print their fields`() {
        assertEquals(recording().hashCode(), recording().hashCode())
        assertEquals(source().hashCode(), source().hashCode())
        assertEquals(timing().hashCode(), timing().hashCode())
        assertEquals(chapter().hashCode(), chapter().hashCode())
        assertEquals(
            "AudioBible(id=opaque.recording, title=Example Audio Bible, isDramatized=true, hasTimings=true, " +
                "copyright=Example Audio Credit, organizationId=84069737-b409-40cc-95d5-c819edbe9a05, " +
                "bibleIds=[111, 222], languageTag=en)",
            recording().toString(),
        )
        assertEquals(
            "AudioBiblePlaybackSource(url=https://media.example.test/a.mp3, format=mp3)",
            source().toString(),
        )
        assertEquals(
            "AudioBibleTiming(passageId=JHN.3.16, startMilliseconds=0, endMilliseconds=1000)",
            timing().toString(),
        )
        assertEquals(
            "AudioBibleChapter(id=3, passageId=JHN.3, durationMilliseconds=279300, " +
                "playbackSources=[AudioBiblePlaybackSource(url=https://media.example.test/a.mp3, format=mp3)], " +
                "timings=[AudioBibleTiming(passageId=JHN.3.16, startMilliseconds=0, endMilliseconds=1000)])",
            chapter().toString(),
        )
    }

    @Test
    fun `test a different field changes the hash`() {
        assertNotEquals(recording().hashCode(), recording(copyright = null).hashCode())
        assertNotEquals(recording().hashCode(), recording(organizationId = null).hashCode())
        assertNotEquals(timing().hashCode(), timing(startMilliseconds = 287).hashCode())
        assertNotEquals(chapter().hashCode(), chapter(timings = null).hashCode())
        assertNotEquals(source().hashCode(), AudioBiblePlaybackSource(url = "https://other", format = "hls").hashCode())
    }
}
