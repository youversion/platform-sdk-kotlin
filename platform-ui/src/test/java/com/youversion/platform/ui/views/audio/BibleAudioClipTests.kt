package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BibleAudioClipTests {
    private val url = "https://example.test/chapter.mp3"

    private fun reference(
        firstVerse: Int,
        lastVerse: Int,
    ): BibleReference =
        BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1, verseStart = firstVerse, verseEnd = lastVerse)

    private fun cue(
        passageId: String,
        startMilliseconds: Long,
        endMilliseconds: Long,
    ): BibleAudioCue = BibleAudioCue(passageId, startMilliseconds, endMilliseconds)

    private fun clip(
        reference: BibleReference,
        vararg cues: BibleAudioCue,
    ): BibleAudioClip? = BibleAudioClip.clip(reference, url, "mp3", cues.toList())

    @Test
    fun `an exact range starting at verse 1 plays from zero to its last verse's end`() {
        val result =
            clip(
                reference(1, 3),
                cue("GEN.1.3", 4_000, 7_000),
                cue("GEN.1.1", 0, 2_000),
                cue("GEN.1.2", 2_000, 4_000),
                cue("GEN.1.4", 7_000, 10_000),
            )

        assertEquals(BibleAudioClip(url, "mp3", 0, 7_000), result)
        assertEquals(7_000, result?.durationMilliseconds)
    }

    @Test
    fun `a passage starting at verse 1 ignores its first cue's start`() {
        val cues = arrayOf(cue("GEN.1.1", 640, 7_080), cue("GEN.1.2", 7_080, 9_920))

        assertEquals(BibleAudioClip(url, "mp3", 0, 7_080), clip(reference(1, 1), *cues))
        assertEquals(BibleAudioClip(url, "mp3", 0, 9_920), clip(reference(1, 2), *cues))
    }

    @Test
    fun `a passage starting after verse 1 starts at its first cue`() {
        val result = clip(reference(2, 2), cue("GEN.1.1", 640, 7_080), cue("GEN.1.2", 7_080, 9_920))

        assertEquals(BibleAudioClip(url, "mp3", 7_080, 9_920), result)
    }

    @Test
    fun `a single cue for the whole passage wins over separate verse cues`() {
        val result =
            clip(
                reference(2, 3),
                cue("GEN.1.2", 1_000, 2_000),
                cue("GEN.1.3", 2_000, 3_000),
                cue("GEN.1.2-3", 900, 3_500),
            )

        assertEquals(BibleAudioClip(url, "mp3", 900, 3_500), result)
    }

    @Test
    fun `cues for only part of the passage leave it without audio`() {
        assertNull(clip(reference(1, 3), cue("GEN.1.1-2", 0, 4_000)))
    }

    @Test
    fun `consecutive verses whose timings overlap at the boundary are accepted`() {
        val result = clip(reference(1, 2), cue("GEN.1.1", 0, 2_000), cue("GEN.1.2", 1_900, 4_000))

        assertEquals(BibleAudioClip(url, "mp3", 0, 4_000), result)
    }

    @Test
    fun `a verse cue that ends before the previous one is not part of the chain`() {
        assertNull(clip(reference(2, 3), cue("GEN.1.2", 1_000, 3_000), cue("GEN.1.3", 1_500, 2_500)))
    }

    @Test
    fun `a verse cue that starts before the previous one is not part of the chain`() {
        assertNull(clip(reference(2, 3), cue("GEN.1.2", 1_000, 3_000), cue("GEN.1.3", 900, 4_000)))
    }

    @Test
    fun `a dead end in the chain falls back to another cue for the same verse`() {
        val result =
            clip(
                reference(2, 5),
                cue("GEN.1.2", 1_000, 2_000),
                cue("GEN.1.3-4", 2_000, 4_000),
                cue("GEN.1.3", 2_000, 3_000),
                cue("GEN.1.4", 3_000, 3_800),
                cue("GEN.1.5", 3_500, 3_900),
            )

        assertEquals(BibleAudioClip(url, "mp3", 1_000, 3_900), result)
    }

    @Test
    fun `a combined cue covers both its verses and neither alone`() {
        for (passageId in listOf("GEN.1.16-17", "GEN.1.16-GEN.1.17", "GEN.1.16+GEN.1.17")) {
            val combined = cue(passageId, 16_000, 20_000)

            assertEquals(BibleAudioClip(url, "mp3", 16_000, 20_000), clip(reference(16, 17), combined), passageId)
            assertNull(clip(reference(16, 16), combined), passageId)
            assertNull(clip(reference(17, 17), combined), passageId)
        }
    }

    @Test
    fun `a compound cue may skip verses another cue reads`() {
        val result =
            clip(
                reference(1, 3),
                cue("GEN.1.1+GEN.1.3", 0, 3_000),
                cue("GEN.1.2", 3_000, 4_000),
            )

        assertEquals(BibleAudioClip(url, "mp3", 0, 4_000), result)
    }

    @Test
    fun `a missing verse leaves the passage without audio`() {
        assertNull(clip(reference(1, 3), cue("GEN.1.1", 0, 2_000), cue("GEN.1.3", 4_000, 7_000)))
        assertNull(clip(reference(1, 1)))
    }

    @Test
    fun `a cue with no length or a negative start is ignored`() {
        assertNull(
            clip(reference(1, 3), cue("GEN.1.1", 0, 2_000), cue("GEN.1.2", 2_000, 2_000), cue("GEN.1.3", 4_000, 7_000)),
        )
        assertNull(clip(reference(2, 2), cue("GEN.1.2", -1, 2_000)))
        assertNull(clip(reference(2, 2), cue("GEN.1.2", 3_000, 2_000)))
    }

    @Test
    fun `a cue for verses outside the chapter or the passage is ignored`() {
        val invalid =
            listOf(
                "GEN.1.1+GEN.1.3",
                "GEN.1.1-GEN.2.3",
                "GEN.2.1-3",
                "GEN.1.0-3",
                "GEN.1.3-1",
                "GEN.1.1-2-3",
                "GEN.1.1+GEN.1.2-3",
                "GEN.1.3+GEN.1.2+GEN.1.1",
                "GEN.1.2+GEN.1.2+GEN.1.3",
                "GEN.1.x",
                "GEN.1.1-",
                "EXO.1.1-3",
                "GEN.1.1-4",
            )
        for (passageId in invalid) {
            assertNull(clip(reference(1, 3), cue(passageId, 0, 7_000)), passageId)
        }
    }

    @Test
    fun `a whole chapter has no clip`() {
        val chapter = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1)

        assertNull(BibleAudioClip.clip(chapter, url, "mp3", listOf(cue("GEN.1.1", 0, 2_000))))
    }

    @Test
    fun `a lowercase book matches the chapter's uppercase cues`() {
        val lowercase = BibleReference(versionId = 111, bookUSFM = "gen", chapter = 1, verse = 2)

        assertEquals(
            BibleAudioClip(url, "mp3", 1_000, 2_000),
            BibleAudioClip.clip(lowercase, url, "mp3", listOf(cue("GEN.1.2", 1_000, 2_000))),
        )
    }
}
