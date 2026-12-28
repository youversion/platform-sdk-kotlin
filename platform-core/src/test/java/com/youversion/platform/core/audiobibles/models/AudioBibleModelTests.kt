package com.youversion.platform.core.audiobibles.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AudioBibleModelTests {
    private fun recording(
        id: String = "opaque.recording",
        stableId: String? = "stable.recording",
        title: String = "Example Audio Bible",
        isDramatized: Boolean = true,
        hasTimings: Boolean = true,
        copyright: String? = "Example Audio Credit",
        organizationId: String? = "84069737-b409-40cc-95d5-c819edbe9a05",
        versionIds: List<Int> = listOf(111, 222),
        languageTag: String = "en",
    ) = AudioBible(
        id = id,
        stableId = stableId,
        title = title,
        isDramatized = isDramatized,
        hasTimings = hasTimings,
        copyright = copyright,
        organizationId = organizationId,
        versionIds = versionIds,
        languageTag = languageTag,
    )

    private fun source(
        url: String = "https://media.example.test/a.mp3",
        format: String = "mp3",
    ) = AudioBiblePlaybackSource(url = url, format = format)

    private fun timing(
        passageId: String = "JHN.3.16",
        startMilliseconds: Int = 0,
        endMilliseconds: Int = 1000,
    ) = AudioBibleTiming(
        passageId = passageId,
        startMilliseconds = startMilliseconds,
        endMilliseconds = endMilliseconds,
    )

    private fun chapter(
        id: String = "3",
        passageId: String = "JHN.3",
        durationMilliseconds: Int = 279300,
        playbackSources: List<AudioBiblePlaybackSource> = listOf(source()),
        timings: List<AudioBibleTiming>? = listOf(timing()),
    ) = AudioBibleChapter(
        id = id,
        passageId = passageId,
        durationMilliseconds = durationMilliseconds,
        playbackSources = playbackSources,
        timings = timings,
    )

    private fun <T : Any> assertEqualityContract(
        create: () -> T,
        variants: List<T>,
    ) {
        val model = create()
        val equal = create()
        assertTrue(model.equals(model))
        assertEquals(model, equal)
        assertEquals(model.hashCode(), equal.hashCode())
        assertNotEquals<Any?>(model, null)
        assertNotEquals<Any>(model, "not a model")
        variants.forEach { variant -> assertNotEquals(model, variant, variant.toString()) }
    }

    @Test
    fun `test equal audio models hash alike and print their fields`() {
        assertEquals(recording().hashCode(), recording().hashCode())
        assertEquals(source().hashCode(), source().hashCode())
        assertEquals(timing().hashCode(), timing().hashCode())
        assertEquals(chapter().hashCode(), chapter().hashCode())
        assertEquals(
            "AudioBible(id=opaque.recording, stableId=stable.recording, title=Example Audio Bible, " +
                "isDramatized=true, hasTimings=true, copyright=Example Audio Credit, " +
                "organizationId=84069737-b409-40cc-95d5-c819edbe9a05, versionIds=[111, 222], languageTag=en)",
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
        assertNotEquals(recording().hashCode(), recording(stableId = "other.stable").hashCode())
        assertNotEquals(recording().hashCode(), recording(stableId = null).hashCode())
        assertNotEquals(recording().hashCode(), recording(copyright = null).hashCode())
        assertNotEquals(recording().hashCode(), recording(organizationId = null).hashCode())
        assertNotEquals(timing().hashCode(), timing(startMilliseconds = 287).hashCode())
        assertNotEquals(chapter().hashCode(), chapter(timings = null).hashCode())
        assertNotEquals(source().hashCode(), AudioBiblePlaybackSource(url = "https://other", format = "hls").hashCode())
    }

    @Test
    fun `test audio bibles are equal only when every field matches`() {
        assertEqualityContract(
            create = { recording() },
            variants =
                listOf(
                    recording(id = "other.recording"),
                    recording(stableId = "other.stable"),
                    recording(stableId = null),
                    recording(title = "Other title"),
                    recording(isDramatized = false),
                    recording(hasTimings = false),
                    recording(copyright = null),
                    recording(organizationId = null),
                    recording(versionIds = listOf(111)),
                    recording(languageTag = "es"),
                ),
        )
    }

    @Test
    fun `test audio bibles without a stable id are equal and hash alike`() {
        assertEqualityContract(
            create = { recording(stableId = null) },
            variants = listOf(recording()),
        )
    }

    @Test
    fun `test audio bible chapters are equal only when every field matches`() {
        assertEqualityContract(
            create = { chapter() },
            variants =
                listOf(
                    chapter(id = "4"),
                    chapter(passageId = "JHN.4"),
                    chapter(durationMilliseconds = 1),
                    chapter(playbackSources = emptyList()),
                    chapter(timings = null),
                ),
        )
    }

    @Test
    fun `test audio bible playback sources are equal only when every field matches`() {
        assertEqualityContract(
            create = { source() },
            variants =
                listOf(
                    source(url = "https://media.example.test/b.mp3"),
                    source(format = "hls"),
                ),
        )
    }

    @Test
    fun `test audio bible timings are equal only when every field matches`() {
        assertEqualityContract(
            create = { timing() },
            variants =
                listOf(
                    timing(passageId = "JHN.3.17"),
                    timing(startMilliseconds = 287),
                    timing(endMilliseconds = 2000),
                ),
        )
    }
}
