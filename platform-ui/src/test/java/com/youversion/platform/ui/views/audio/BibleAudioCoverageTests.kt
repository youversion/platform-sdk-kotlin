package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BibleAudioCoverageTests {
    private val url = "https://example.test/chapter.mp3"
    private val chapter = BibleReference(versionId = 111, bookUSFM = "GEN", chapter = 1)

    private fun verse(number: Int): BibleReference = BibleReference(111, "GEN", 1, number)

    private fun cover(
        reference: BibleReference,
        durationMilliseconds: Long,
        vararg cues: BibleAudioCue,
    ): BibleAudioCoverage? = BibleAudioClip.cover(reference, url, "mp3", cues.toList(), durationMilliseconds)

    @Test
    fun `a whole chapter plays from zero through the chapter audio's length with its timed verses`() {
        val coverage =
            cover(
                chapter,
                12_000,
                BibleAudioCue("GEN.1.2", 5_000, 9_000),
                BibleAudioCue("GEN.1.1", 2_000, 5_000),
            )

        assertEquals(BibleAudioClip(url, "mp3", 0, 12_000), coverage?.clip)
        assertEquals(listOf(listOf(verse(1)), listOf(verse(2))), coverage?.verses?.map { it.references })
        assertEquals(listOf(2_000L, 5_000L), coverage?.verses?.map { it.startMilliseconds })
    }

    @Test
    fun `an untimed whole chapter plays from zero through its length with no verses`() {
        val coverage = cover(chapter, 12_000)

        assertEquals(BibleAudioClip(url, "mp3", 0, 12_000), coverage?.clip)
        assertTrue(coverage?.verses.orEmpty().isEmpty())
    }

    @Test
    fun `a whole chapter with no audio length has no coverage`() {
        assertNull(cover(chapter, 0, BibleAudioCue("GEN.1.1", 0, 2_000)))
    }

    @Test
    fun `a whole chapter skips cues for other chapters and verses another cue already read`() {
        val coverage =
            cover(
                chapter,
                12_000,
                BibleAudioCue("GEN.1.1", 0, 2_000),
                BibleAudioCue("GEN.2.1", 2_000, 3_000),
                BibleAudioCue("GEN.1.1", 2_000, 4_000),
                BibleAudioCue("GEN.1.2", 4_000, 6_000),
            )

        assertEquals(listOf(listOf(verse(1)), listOf(verse(2))), coverage?.verses?.map { it.references })
    }

    @Test
    fun `a grouped cue is one verse naming every verse it reads`() {
        val coverage =
            cover(chapter, 9_000, BibleAudioCue("GEN.1.1+GEN.1.3", 0, 3_000), BibleAudioCue("GEN.1.2", 3_000, 4_000))

        assertEquals(listOf(listOf(verse(1), verse(3)), listOf(verse(2))), coverage?.verses?.map { it.references })
    }

    @Test
    fun `a passage is covered by the chain of cues that read it exactly`() {
        val passage = BibleReference(111, "GEN", 1, 2, 3)
        val coverage =
            cover(
                passage,
                12_000,
                BibleAudioCue("GEN.1.1", 0, 2_000),
                BibleAudioCue("GEN.1.2", 2_000, 4_000),
                BibleAudioCue("GEN.1.3", 4_000, 7_000),
                BibleAudioCue("GEN.1.4", 7_000, 9_000),
            )

        assertEquals(BibleAudioClip(url, "mp3", 2_000, 7_000), coverage?.clip)
        assertEquals(listOf(listOf(verse(2)), listOf(verse(3))), coverage?.verses?.map { it.references })
    }

    @Test
    fun `a passage the cues do not cover exactly has no coverage`() {
        val passage = BibleReference(111, "GEN", 1, 1, 3)

        assertNull(cover(passage, 12_000, BibleAudioCue("GEN.1.1", 0, 2_000), BibleAudioCue("GEN.1.3", 4_000, 7_000)))
        assertNull(cover(passage, 12_000))
    }

    @Test
    fun `a passage from verse 1 with a late first cue starts at zero and keeps the cue's start for verse 1`() {
        val passage = BibleReference(111, "GEN", 1, 1, 2)
        val coverage =
            cover(passage, 12_000, BibleAudioCue("GEN.1.1", 640, 7_080), BibleAudioCue("GEN.1.2", 7_080, 9_920))

        assertEquals(0L, coverage?.clip?.startMilliseconds)
        assertEquals(640L, coverage?.verses?.first()?.startMilliseconds)
    }
}
