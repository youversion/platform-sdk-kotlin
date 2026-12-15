package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.bibles.domain.BibleReference

/**
 * The span of one recording's chapter audio that reads a passage.
 *
 * @property url Where the chapter audio is served.
 * @property format The audio's format as the platform names it, `mp3` or `hls`.
 * @property startMilliseconds Where the passage starts in the chapter audio.
 * @property endMilliseconds Where the passage ends in the chapter audio.
 */
internal data class BibleAudioClip(
    val url: String,
    val format: String,
    val startMilliseconds: Long,
    val endMilliseconds: Long,
) {
    /** The length of the passage's audio. */
    val durationMilliseconds: Long
        get() = endMilliseconds - startMilliseconds

    companion object {
        /** Allows rounding differences between verse timings, the chapter's duration, and the media's duration. */
        const val DURATION_TOLERANCE_MILLISECONDS: Long = 50L

        /**
         * Finds the clip for [reference] only when [cues] time every one of its verses, and no other verse.
         *
         * Delegates to [cover], so a card and the reader agree on which passages play.
         *
         * @return The clip, or `null` for a whole chapter or a passage the cues do not cover exactly.
         */
        fun clip(
            reference: BibleReference,
            url: String,
            format: String,
            cues: List<BibleAudioCue>,
        ): BibleAudioClip? {
            if (reference.verseStart == null) return null
            return cover(reference, url, format, cues, durationMilliseconds = 0L)?.clip
        }

        /**
         * Finds the span of a recording's chapter audio that reads [reference], and the verses timed inside it.
         *
         * A whole chapter plays from `0` through [durationMilliseconds], with or without timings, and its verses are
         * the timed cues in playback order. A passage needs [cues] that time every one of its verses, and no other
         * verse: a single cue that reads exactly the passage wins, and otherwise the clip runs from the first to the
         * last of a chain of cues that read each verse once, each starting no earlier and ending later than the one
         * before. A passage that starts at verse 1 plays from the start of the chapter audio, matching the YouVersion
         * Bible app, so the chapter's preamble is heard.
         *
         * @param durationMilliseconds The length of the chapter audio, used only for a whole chapter.
         * @return The coverage, or `null` for a whole chapter with no length or a passage the cues do not cover
         *     exactly.
         */
        fun cover(
            reference: BibleReference,
            url: String,
            format: String,
            cues: List<BibleAudioCue>,
            durationMilliseconds: Long,
        ): BibleAudioCoverage? {
            val firstVerse =
                reference.verseStart ?: return coverChapter(reference, url, format, cues, durationMilliseconds)
            val requestedVerses = firstVerse..(reference.verseEnd ?: firstVerse)
            val eligibleCues = timedCues(reference, cues, requestedVerses)
            val coveredVerses = eligibleCues.flatMapTo(mutableSetOf()) { it.verses }
            if (coveredVerses.size.toLong() != requestedVerses.last.toLong() - requestedVerses.first + 1) return null
            val path =
                eligibleCues
                    .firstOrNull { it.verses == coveredVerses }
                    ?.let { listOf(it) }
                    ?: completePath(eligibleCues, coveredVerses)
                    ?: return null
            val clip =
                BibleAudioClip(
                    url = url,
                    format = format,
                    startMilliseconds = if (firstVerse == 1) 0L else path.first().startMilliseconds,
                    endMilliseconds = path.last().endMilliseconds,
                )
            return BibleAudioCoverage(clip, path.map { it.verse(reference) })
        }

        private fun coverChapter(
            reference: BibleReference,
            url: String,
            format: String,
            cues: List<BibleAudioCue>,
            durationMilliseconds: Long,
        ): BibleAudioCoverage? {
            if (durationMilliseconds <= 0) return null
            val coveredVerses = mutableSetOf<Int>()
            val verses =
                timedCues(reference, cues, 1..Int.MAX_VALUE)
                    .filter { it.endMilliseconds <= durationMilliseconds && coveredVerses.addAll(it.verses) }
                    .map { it.verse(reference) }
            return BibleAudioCoverage(BibleAudioClip(url, format, 0L, durationMilliseconds), verses)
        }

        private fun timedCues(
            reference: BibleReference,
            cues: List<BibleAudioCue>,
            requestedVerses: IntRange,
        ): List<TimedCue> {
            val prefix = reference.chapterUSFM + "."
            return cues
                .mapNotNull { cue -> cue.timed(prefix, requestedVerses) }
                .sortedBy { it.startMilliseconds }
        }

        private fun TimedCue.verse(reference: BibleReference): BibleAudioVerse =
            BibleAudioVerse(
                references =
                    verses.sorted().map {
                        BibleReference(
                            reference.versionId,
                            reference.bookUSFM,
                            reference.chapter,
                            it,
                        )
                    },
                startMilliseconds = startMilliseconds,
                endMilliseconds = endMilliseconds,
            )

        private fun BibleAudioCue.timed(
            chapterPrefix: String,
            requestedVerses: IntRange,
        ): TimedCue? {
            if (startMilliseconds < 0 || endMilliseconds <= startMilliseconds) return null
            val verses = verseNumbers(chapterPrefix, requestedVerses) ?: return null
            return TimedCue(verses, startMilliseconds, endMilliseconds)
        }

        private fun BibleAudioCue.verseNumbers(
            chapterPrefix: String,
            requestedVerses: IntRange,
        ): Set<Int>? {
            if (!passageId.startsWith(chapterPrefix)) return null
            val parts = passageId.split('-', '+')
            val verses = parts.mapNotNull { it.removePrefix(chapterPrefix).toIntOrNull() }
            if (verses.size != parts.size) return null
            val first = verses.first()
            val last = verses.last()
            if (first <= 0 || first > last || first < requestedVerses.first || last > requestedVerses.last) {
                return null
            }
            val isCompound = '+' in passageId
            return when {
                isCompound && ('-' in passageId || verses.zipWithNext().any { (a, b) -> a >= b }) -> null
                isCompound -> verses.toSet()
                verses.size > 2 -> null
                else -> (first..last).toSet()
            }
        }

        private fun completePath(
            cues: List<TimedCue>,
            requestedVerses: Set<Int>,
        ): List<TimedCue>? {
            val cuesByFirstVerse = cues.indices.groupBy { cues[it].verses.min() }
            val deadEnds = mutableSetOf<SearchStep>()

            fun path(
                remaining: Set<Int>,
                previous: Int?,
            ): List<TimedCue>? {
                val firstRemaining = remaining.minOrNull() ?: return emptyList()
                val step = SearchStep(remaining, previous)
                if (step in deadEnds) return null
                for (index in cuesByFirstVerse[firstRemaining].orEmpty()) {
                    val cue = cues[index]
                    val previousCue = previous?.let { cues[it] }
                    val isInOrder =
                        previousCue == null ||
                            (
                                cue.startMilliseconds >= previousCue.startMilliseconds &&
                                    cue.endMilliseconds > previousCue.endMilliseconds
                            )
                    if (remaining.containsAll(cue.verses) && isInOrder) {
                        path(remaining - cue.verses, index)?.let { return listOf(cue) + it }
                    }
                }
                deadEnds += step
                return null
            }

            return path(requestedVerses, null)
        }
    }

    private class TimedCue(
        val verses: Set<Int>,
        val startMilliseconds: Long,
        val endMilliseconds: Long,
    )

    private data class SearchStep(
        val remaining: Set<Int>,
        val previous: Int?,
    )
}

/**
 * The span of a recording's chapter audio that reads a passage, and the verses timed inside it.
 *
 * @property clip The span that reads the passage.
 * @property verses The timed verses inside [clip] in playback order, empty when the chapter is untimed.
 */
internal class BibleAudioCoverage(
    val clip: BibleAudioClip,
    val verses: List<BibleAudioVerse>,
)

/**
 * The span of a chapter's audio that reads a verse or a group of verses.
 *
 * @property passageId The verses read, in USFM, such as `JHN.3.16`, `JHN.3.16-17`, `JHN.3.16-JHN.3.17` or
 *     `JHN.3.16+JHN.3.18`.
 * @property startMilliseconds Where the span starts in the chapter audio.
 * @property endMilliseconds Where the span ends in the chapter audio.
 */
internal data class BibleAudioCue(
    val passageId: String,
    val startMilliseconds: Long,
    val endMilliseconds: Long,
)
