package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.bibles.domain.BibleReference
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class BibleAudioChapterRecordingTests {
    private val chapter = BibleReference(versionId = 111, bookUSFM = "JHN", chapter = 1)

    private fun recording(
        vararg cues: BibleAudioCue,
        stableId: String? = null,
    ): BibleAudioChapterRecording {
        val coverage = BibleAudioClip.cover(chapter, "https://example.test/a.mp3", "mp3", cues.toList(), 30_000)!!
        return BibleAudioChapterRecording("niv", "NIV", false, null, chapter, coverage.clip, coverage.verses, stableId)
    }

    private val listenersBible =
        recording(
            BibleAudioCue("JHN.1.1", 4_200, 9_000),
            BibleAudioCue("JHN.1.2", 9_000, 12_000),
            BibleAudioCue("JHN.1.3+JHN.1.4", 12_000, 18_000),
            BibleAudioCue("JHN.1.5", 20_000, 24_000),
        )

    private fun verseNumbers(verse: BibleAudioVerse?): List<Int?>? = verse?.references?.map { it.verseStart }

    @Test
    fun `the chapter's preamble before verse 1's late cue shows verse 1`() {
        assertEquals(0L, listenersBible.startMilliseconds)
        assertEquals(listOf(1), verseNumbers(listenersBible.displayedVerse(0)))
    }

    @Test
    fun `the displayed verse follows the cue that contains the position`() {
        assertEquals(listOf(1), verseNumbers(listenersBible.displayedVerse(8_999)))
        assertEquals(listOf(2), verseNumbers(listenersBible.displayedVerse(9_000)))
        assertEquals(listOf(3, 4), verseNumbers(listenersBible.displayedVerse(15_000)))
    }

    @Test
    fun `a gap between cues keeps the previous verse`() {
        assertEquals(listOf(3, 4), verseNumbers(listenersBible.displayedVerse(19_000)))
    }

    @Test
    fun `next from verse 1 is verse 2, and a grouped verse is one step`() {
        val first = listenersBible.displayedVerse(0)!!
        val second = listenersBible.adjacentVerse(first, isNext = true)!!
        val grouped = listenersBible.adjacentVerse(second, isNext = true)!!

        assertEquals(listOf(2), verseNumbers(second))
        assertEquals(listOf(3, 4), verseNumbers(grouped))
        assertEquals(listOf(5), verseNumbers(listenersBible.adjacentVerse(grouped, isNext = true)))
        assertEquals(listOf(2), verseNumbers(listenersBible.adjacentVerse(grouped, isNext = false)))
    }

    @Test
    fun `going back to verse 1 lands on its cue's start, not the preamble`() {
        val second = listenersBible.displayedVerse(9_000)!!

        assertEquals(4_200L, listenersBible.adjacentVerse(second, isNext = false)?.startMilliseconds)
    }

    @Test
    fun `there is no verse before the first or after the last`() {
        val first = listenersBible.displayedVerse(0)!!
        val last = listenersBible.displayedVerse(29_000)!!

        assertNull(listenersBible.adjacentVerse(first, isNext = false))
        assertNull(listenersBible.adjacentVerse(last, isNext = true))
    }

    @Test
    fun `an untimed recording shows no verse`() {
        assertNull(recording().displayedVerse(5_000))
    }

    @Test
    fun `a verse is found by any reference its cue reads`() {
        assertEquals(listOf(3, 4), verseNumbers(listenersBible.verseContaining(BibleReference(111, "JHN", 1, 4))))
        assertNull(listenersBible.verseContaining(BibleReference(111, "JHN", 1, 6)))
    }

    @Test
    fun `recordings with the same stable id are equal and share a hash code`() {
        assertEquals(recording(stableId = "stable-niv"), recording(stableId = "stable-niv"))
        assertEquals(recording(stableId = "stable-niv").hashCode(), recording(stableId = "stable-niv").hashCode())
        assertEquals(recording(stableId = null), recording(stableId = null))
        assertEquals(recording(stableId = null).hashCode(), recording(stableId = null).hashCode())
    }

    @Test
    fun `recordings that differ only by stable id are not equal`() {
        val recording = recording(stableId = "stable-niv")

        assertNotEquals(recording, recording(stableId = "stable-other"))
        assertNotEquals(recording.hashCode(), recording(stableId = "stable-other").hashCode())
        assertNotEquals(recording, recording(stableId = null))
        assertNotEquals(recording.hashCode(), recording(stableId = null).hashCode())
    }

    @Test
    fun `the description names the stable id, or null without one`() {
        assertContains(recording(stableId = "stable-niv").toString(), "stableId=stable-niv")
        assertContains(recording(stableId = null).toString(), "stableId=null")
    }
}
