package com.youversion.platform.reader.audio

import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleBookIntro
import com.youversion.platform.core.bibles.models.BibleChapter
import com.youversion.platform.core.bibles.models.BibleVerse
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.domain.Storage
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.UserSettingsRepository
import com.youversion.platform.ui.views.audio.BibleAudioChapterLoader
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent

internal const val VERSION_ID = 111

internal val genesis1 = BibleReference(VERSION_ID, "GEN", 1)
internal val genesis2 = BibleReference(VERSION_ID, "GEN", 2)
internal val exodus1 = BibleReference(VERSION_ID, "EXO", 1)
internal val genesis1Verses1To3 = BibleReference(VERSION_ID, "GEN", 1, verseStart = 1, verseEnd = 3)

/** Genesis 1–2, then Exodus 1, which has an intro and ends the Bible. */
internal val testVersion =
    BibleVersion(
        id = VERSION_ID,
        abbreviation = "NIV",
        bookCodes = listOf("GEN", "EXO"),
        books =
            listOf(
                book("GEN", chapterCount = 2),
                book(
                    "EXO",
                    chapterCount = 1,
                    intro = BibleBookIntro(id = "EXO_INTRO", passageId = "EXO.INTRO1", title = "Introduction"),
                ),
            ),
    )

/** Verse 1 from 200 to 3 000 and verse 2 from 3 000 to 5 000, in a chapter 6 000 long. */
internal fun timings(reference: BibleReference): List<AudioBibleTiming> =
    listOf(
        AudioBibleTiming("${reference.chapterUSFM}.1", 200, 3_000),
        AudioBibleTiming("${reference.chapterUSFM}.2", 3_000, 5_000),
    )

private fun book(
    id: String,
    chapterCount: Int,
    intro: BibleBookIntro? = null,
): BibleBook =
    BibleBook(
        id = id,
        title = id,
        fullTitle = null,
        abbreviation = null,
        canon = "old_testament",
        chapters =
            (1..chapterCount).map {
                BibleChapter(
                    id = "$it",
                    passageId = "$id.$it",
                    title = "$it",
                    verses = listOf(BibleVerse(id = "1", passageId = "$id.$it.1", title = "1")),
                )
            },
        intro = intro,
    )

/** A [Storage] that starts with [values], keeps later writes in memory, and lists the keys written in [writtenKeys]. */
internal class InMemoryStorage(
    values: Map<String, Any> = emptyMap(),
) : Storage {
    private val values = values.toMutableMap()
    val writtenKeys = mutableListOf<String>()

    override fun putString(
        key: String,
        value: String?,
    ) = put(key, value)

    override fun getStringOrNull(key: String): String? = values[key] as String?

    override fun putInt(
        key: String,
        value: Int?,
    ) = put(key, value)

    override fun getIntOrNull(key: String): Int? = values[key] as Int?

    override fun putFloat(
        key: String,
        value: Float?,
    ) = put(key, value)

    override fun getFloatOrNull(key: String): Float? = values[key] as Float?

    private fun put(
        key: String,
        value: Any?,
    ) {
        writtenKeys += key
        if (value == null) values.remove(key) else values[key] = value
    }
}

/**
 * A Lyrics session over a stubbed catalog, a [FakeBibleAudioTransport], and a clock the test moves.
 *
 * @param storage Where the reader's settings are saved. Give two fixtures the same one to relaunch the reader.
 */
internal class ReaderLyricsFixture(
    private val scope: TestScope,
    val storage: InMemoryStorage = InMemoryStorage(),
) {
    val api = mockk<AudioBiblesApi>()
    val transport = FakeBibleAudioTransport()
    var elapsedRealtimeMilliseconds = 0L
    val passages = MutableStateFlow(ReaderPassage(null, null))
    val requestedChapters = mutableListOf<BibleReference>()

    fun catalog(
        vararg audioBibles: AudioBible,
        versionId: Int = VERSION_ID,
    ) {
        coEvery { api.audioBibles(versionId = versionId, pageSize = any(), pageToken = null) } returns
            PaginatedResponse(data = audioBibles.toList(), nextPageToken = null)
    }

    fun chapter(
        id: String,
        reference: BibleReference,
        timings: List<AudioBibleTiming>? = timings(reference),
        durationMilliseconds: Int = 6_000,
    ) {
        coEvery { api.chapter(id, reference.bookUSFM, reference.chapter.toString()) } returns
            audioChapter(id, reference, timings, durationMilliseconds)
    }

    fun noChapter(
        id: String,
        reference: BibleReference,
    ) {
        coEvery { api.chapter(id, reference.bookUSFM, reference.chapter.toString()) } returns null
    }

    fun holdChapter(
        id: String,
        reference: BibleReference,
    ): CompletableDeferred<AudioBibleChapter?> {
        val held = CompletableDeferred<AudioBibleChapter?>()
        coEvery { api.chapter(id, reference.bookUSFM, reference.chapter.toString()) } coAnswers { held.await() }
        return held
    }

    fun audioChapter(
        id: String,
        reference: BibleReference,
        timings: List<AudioBibleTiming>? = timings(reference),
        durationMilliseconds: Int = 6_000,
    ): AudioBibleChapter =
        AudioBibleChapter(
            id = id,
            passageId = reference.chapterUSFM,
            durationMilliseconds = durationMilliseconds,
            playbackSources = listOf(AudioBiblePlaybackSource("https://example.test/$id.mp3", "mp3")),
            timings = timings,
        )

    fun viewModel(
        selection: AudioBibleSelection? = null,
        verseTexts: suspend (BibleReference) -> Map<Int, String>? = { mapOf(1 to "In the beginning", 2 to "Empty") },
        passageHost: ReaderPassageHost = ReaderPassageHost(passages) { requestedChapters += it },
        audioMode: BibleReaderAudioMode = BibleReaderAudioMode.Lyrics,
    ): ReaderLyricsViewModel =
        ReaderLyricsViewModel(
            transport = transport,
            loader = BibleAudioChapterLoader(api, StandardTestDispatcher(scope.testScheduler)),
            selection = selection,
            passageHost = passageHost,
            bibleReaderRepository =
                BibleReaderRepository(
                    storage = mockk(relaxed = true),
                    bibleVersionRepository = mockk(relaxed = true),
                    scope = scope.backgroundScope,
                    currentSessionId = { null },
                    sessionIdChanges = emptyFlow(),
                ),
            userSettingsRepository = UserSettingsRepository(storage),
            verseTexts = verseTexts,
            elapsedRealtime = { elapsedRealtimeMilliseconds },
            audioMode = audioMode,
        )

    /** Lets every load that is due run, without moving the clock. */
    fun settle() {
        scope.runCurrent()
    }

    /** Shows [reference] in the reader, on its way elsewhere when [isNavigationPending], and lets the loads run. */
    fun ReaderLyricsViewModel.showInReader(
        reference: BibleReference?,
        version: BibleVersion? = testVersion,
        isNavigationPending: Boolean = false,
    ) {
        passages.value = ReaderPassage(reference, version, isNavigationPending)
        settle()
    }

    /**
     * Applies each chapter the session asked the reader to open, all but the last still on the way to the next, and lets
     * the loads run.
     */
    fun ReaderLyricsViewModel.followChapterRequests() {
        while (requestedChapters.isNotEmpty()) {
            val reference = requestedChapters.removeAt(0)
            showInReader(reference, isNavigationPending = requestedChapters.isNotEmpty())
        }
    }

    /** Opens a session on [reference] with recording `a`. */
    fun ReaderLyricsViewModel.openOn(reference: BibleReference) {
        showInReader(reference)
        onAction(ReaderLyricsViewModel.Action.Open)
    }

    val ReaderLyricsViewModel.active: ReaderLyricsPhase.Active
        get() = state.value.phase as ReaderLyricsPhase.Active
}

internal fun audioBible(
    id: String,
    hasTimings: Boolean = true,
    versionId: Int = VERSION_ID,
    isDramatized: Boolean = false,
    copyright: String? = null,
    stableId: String? = null,
): AudioBible =
    AudioBible(
        id = id,
        title = "Narrator $id",
        isDramatized = isDramatized,
        hasTimings = hasTimings,
        copyright = copyright,
        versionIds = listOf(versionId),
        languageTag = "en",
        stableId = stableId,
    )
