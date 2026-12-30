package com.youversion.platform.reader

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleIntroRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.domain.Storage
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.reader.audio.FakeBibleAudioTransport
import com.youversion.platform.reader.audio.InMemoryStorage
import com.youversion.platform.reader.audio.READER_AUDIO_DRAWER_TAG
import com.youversion.platform.reader.audio.audioBible
import com.youversion.platform.reader.audio.genesis1
import com.youversion.platform.reader.audio.testVersion
import com.youversion.platform.ui.views.audio.BibleAudioTransport
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How long each verse of a timed chapter is read for. */
private const val VERSE_MILLIS = 1_000

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class BibleReaderAudioModeTests {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val transport = FakeBibleAudioTransport()

    private var chapterHtml = """<div><div class="p"><span class="yv-v" v="1"></span>In the beginning</div></div>"""
    private var verseCount = 0

    private val bibleVersionRepository =
        mockk<BibleVersionRepository>(relaxed = true) {
            coEvery { version(any()) } returns testVersion
            coEvery { permittedVersionsListing() } returns listOf(testVersion)
            coEvery { fullVersions(any()) } returns listOf(testVersion)
        }

    private val catalog = PaginatedResponse(data = listOf(audioBible("a"), audioBible("b")), nextPageToken = null)

    private val audioBiblesApi =
        mockk<AudioBiblesApi> {
            coEvery { audioBibles(versionId = any(), pageSize = any(), pageToken = null) } returns catalog
            coEvery { chapter(any(), any(), any()) } answers {
                val chapterId = "${secondArg<String>()}.${thirdArg<String>()}"
                AudioBibleChapter(
                    id = firstArg(),
                    passageId = chapterId,
                    durationMilliseconds = maxOf(6_000, verseCount * VERSE_MILLIS),
                    playbackSources = listOf(AudioBiblePlaybackSource("https://example.test/a.mp3", "mp3")),
                    timings =
                        (1..verseCount)
                            .map { AudioBibleTiming("$chapterId.$it", (it - 1) * VERSE_MILLIS, it * VERSE_MILLIS) }
                            .ifEmpty { null },
                )
            }
        }

    @Before
    fun setUp() {
        mockkObject(BibleAudioTransport.Companion)
        every { BibleAudioTransport.current(any()) } returns transport
        PlatformKoinGraph.start(
            listOf(
                module {
                    single<Context> { ApplicationProvider.getApplicationContext() }
                    single<Storage> { InMemoryStorage() }
                    single { bibleVersionRepository }
                    single {
                        mockk<BibleChapterRepository>(relaxed = true) {
                            coEvery { chapter(any()) } answers { chapterHtml }
                        }
                    }
                    single { mockk<BibleIntroRepository>(relaxed = true) }
                    single { mockk<LanguageRepository>(relaxed = true) }
                    single { BibleHighlightsRepository(api = mockk(relaxed = true)) }
                    single { audioBiblesApi }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
        unmockkObject(BibleAudioTransport.Companion)
    }

    /** Shows [reader] in the current activity, from the one call site that lets a recreated activity restore its state. */
    private fun showInActivity(reader: @Composable () -> Unit) {
        composeTestRule.activityRule.scenario.onActivity { activity -> activity.setContent { reader() } }
        composeTestRule.waitForIdle()
    }

    private fun play(reader: @Composable () -> Unit) {
        showInActivity(reader)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodes(hasContentDescription("Play") and isEnabled())
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription("Play").performClick()
        composeTestRule.waitForIdle()
        assertTrue(transport.isAudible)
    }

    private fun assertLyricsOpen() {
        composeTestRule.onNodeWithContentDescription("Collapse audio controls").assertIsDisplayed()
        composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithText("GEN 1").assertDoesNotExist()
    }

    private fun assertDrawerOpen() {
        composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithText("GEN 1").assertIsDisplayed()
        composeTestRule.onNodeWithText("In the beginning", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a mode equals itself and differs from the other`() {
        assertEquals(BibleReaderAudioMode.Lyrics, BibleReaderAudioMode.Lyrics)
        assertEquals(BibleReaderAudioMode.Drawer.hashCode(), BibleReaderAudioMode.Drawer.hashCode())
        assertNotEquals(BibleReaderAudioMode.Lyrics, BibleReaderAudioMode.Drawer)
        assertNotEquals(BibleReaderAudioMode.Lyrics.hashCode(), BibleReaderAudioMode.Drawer.hashCode())
        assertNotEquals<Any>(BibleReaderAudioMode.Lyrics, "Lyrics")
        assertEquals("BibleReaderAudioMode(name=Lyrics)", BibleReaderAudioMode.Lyrics.toString())
        assertEquals("BibleReaderAudioMode(name=Drawer)", BibleReaderAudioMode.Drawer.toString())
    }

    @Test
    fun `without an audio mode Play opens Lyrics`() {
        play { BibleReader(bibleReference = genesis1) }

        assertLyricsOpen()
    }

    @Test
    fun `without an audio mode a selection and verse actions still open Lyrics`() {
        play {
            BibleReader(
                bibleReference = genesis1,
                verseActions = BibleReaderVerseAction.defaults,
                audioBibleSelection = { _, catalog -> catalog.filter { it.id == "b" } },
            )
        }

        assertLyricsOpen()
        assertEquals(listOf("b"), transport.plays.map { it.recordingId })
    }

    @Test
    fun `the Lyrics audio mode opens Lyrics`() {
        play { BibleReader(bibleReference = genesis1, audioMode = BibleReaderAudioMode.Lyrics) }

        assertLyricsOpen()
    }

    @Test
    fun `the Drawer audio mode opens the drawer below the chapter`() {
        play { BibleReader(bibleReference = genesis1, audioMode = BibleReaderAudioMode.Drawer) }

        assertDrawerOpen()
        assertEquals(listOf("a"), transport.plays.map { it.recordingId })
    }

    @Test
    fun `the Drawer audio mode takes a selection and a trailing bottom bar`() {
        play {
            BibleReader(
                bibleReference = genesis1,
                audioMode = BibleReaderAudioMode.Drawer,
                audioBibleSelection = { _, catalog -> catalog.filter { it.id == "b" } },
            ) {
                Text("Host bar")
            }
        }

        assertDrawerOpen()
        composeTestRule.onNodeWithText("Host bar").assertIsDisplayed()
        assertEquals(listOf("b"), transport.plays.map { it.recordingId })
    }

    @Test
    fun `the Drawer audio mode takes verse actions, a selection, and a trailing bottom bar`() {
        play {
            BibleReader(
                bibleReference = genesis1,
                verseActions = listOf(BibleReaderVerseAction.Copy),
                audioMode = BibleReaderAudioMode.Drawer,
                audioBibleSelection = { _, catalog -> catalog.filter { it.id == "b" } },
            ) {
                Text("Host bar")
            }
        }

        assertDrawerOpen()
        composeTestRule.onNodeWithText("Host bar").assertIsDisplayed()
        assertEquals(listOf("b"), transport.plays.map { it.recordingId })
    }

    @Test
    fun `a host that changes the audio mode moves the open session and keeps it playing`() {
        var audioMode by mutableStateOf(BibleReaderAudioMode.Lyrics)
        play { BibleReader(bibleReference = genesis1, audioMode = audioMode) }
        assertLyricsOpen()

        audioMode = BibleReaderAudioMode.Drawer
        composeTestRule.waitForIdle()

        assertDrawerOpen()
        assertTrue(transport.isAudible)

        audioMode = BibleReaderAudioMode.Lyrics
        composeTestRule.waitForIdle()

        composeTestRule
            .onAllNodesWithTag(
                READER_AUDIO_DRAWER_TAG,
            ).fetchSemanticsNodes()
            .let { assertTrue(it.isEmpty()) }
        composeTestRule.onAllNodesWithText("GEN 1").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        assertTrue(transport.isAudible)
        assertEquals(1, transport.plays.size)
    }

    @Test
    fun `opening Versions, References, or Fonts and going back keeps Drawer playback`() {
        mockkObject(YouVersionApi)
        coEvery { YouVersionApi.hasValidToken() } returns true
        try {
            play { BibleReader(bibleReference = genesis1, audioMode = BibleReaderAudioMode.Drawer) }
            assertDrawerOpen()

            composeTestRule.onNodeWithText("NIV").performClick()
            composeTestRule.onNodeWithText("Bible Versions").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()
            assertDrawerOpen()
            assertTrue(transport.isAudible)

            composeTestRule.onNodeWithText("GEN 1").performClick()
            composeTestRule.onNodeWithText("Books").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()
            assertDrawerOpen()
            assertTrue(transport.isAudible)

            composeTestRule.onNodeWithContentDescription("More").performClick()
            composeTestRule.onNodeWithText("Fonts & Settings").performClick()
            composeTestRule.onNodeWithTag("font_display_button").performClick()
            composeTestRule.onNodeWithText("Font").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()
            assertDrawerOpen()
            assertTrue(transport.isAudible)
            assertEquals(1, transport.plays.size)
        } finally {
            unmockkObject(YouVersionApi)
        }
    }

    @Test
    fun `a version chosen in Versions plays although the chapter ends before that version loads`() {
        val otherVersion =
            BibleVersion(
                id = genesis1.versionId + 1,
                abbreviation = "ESV",
                title = "Other version",
                books = testVersion.books,
            )
        val otherVersionResponse = CompletableDeferred<BibleVersion>()
        coEvery { bibleVersionRepository.version(otherVersion.id) } coAnswers { otherVersionResponse.await() }
        coEvery { bibleVersionRepository.permittedVersionsListing() } returns listOf(testVersion, otherVersion)
        coEvery { bibleVersionRepository.fullVersions(any()) } returns listOf(testVersion, otherVersion)
        coEvery {
            audioBiblesApi.audioBibles(versionId = otherVersion.id, pageSize = any(), pageToken = null)
        } returns PaginatedResponse(data = listOf(audioBible("c", versionId = otherVersion.id)), nextPageToken = null)
        mockkObject(YouVersionApi)
        coEvery { YouVersionApi.hasValidToken() } returns true
        try {
            play(reader(BibleReaderAudioMode.Drawer))
            composeTestRule.onNodeWithText("NIV").performClick()
            composeTestRule.onNodeWithText("Other version").performClick()
            composeTestRule.waitForIdle()

            composeTestRule.runOnIdle { transport.complete() }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("GEN 1").assertIsDisplayed()
            composeTestRule.onNodeWithText("NIV").assertIsDisplayed()
            assertEquals(listOf(genesis1), transport.plays.map { it.reference })

            composeTestRule.runOnIdle { otherVersionResponse.complete(otherVersion) }
            composeTestRule.waitUntil(timeoutMillis = 5_000) { composeTestRule.runOnIdle { transport.plays.size > 1 } }

            composeTestRule.onNodeWithText("GEN 1").assertIsDisplayed()
            composeTestRule.onNodeWithText("ESV").assertIsDisplayed()
            assertEquals(
                listOf(genesis1, genesis1.withVersionId(otherVersion.id)),
                transport.plays.map { it.reference },
            )
            assertTrue(transport.isAudible)
        } finally {
            unmockkObject(YouVersionApi)
        }
    }

    private fun reader(audioMode: BibleReaderAudioMode): @Composable () -> Unit =
        { BibleReader(bibleReference = genesis1, audioMode = audioMode) }

    /** Recreates the activity as a rotation does, which keeps its view models, and shows the reader again. */
    private fun rotate(audioMode: BibleReaderAudioMode) {
        composeTestRule.activityRule.scenario.recreate()
        showInActivity(reader(audioMode))
    }

    private fun assertSessionEnded() {
        assertNull(transport.state.value.activeOwnerId)
        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Expand audio controls").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Collapse audio controls").assertDoesNotExist()
        assertNull(transport.state.value.activeOwnerId)
    }

    @Test
    fun `stopping the screen stops the audio and leaves Lyrics`() {
        play(reader(BibleReaderAudioMode.Lyrics))
        assertLyricsOpen()

        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        assertSessionEnded()
    }

    @Test
    fun `stopping the screen stops a collapsed drawer's audio and ends its session`() {
        play(reader(BibleReaderAudioMode.Drawer))
        toolbarButton("Collapse audio controls").performClick()
        composeTestRule.onNodeWithTag(READER_AUDIO_DRAWER_TAG).assertDoesNotExist()

        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        assertSessionEnded()
    }

    @Test
    fun `removing the reader stops the audio in either mode`() {
        var audioMode by mutableStateOf(BibleReaderAudioMode.Lyrics)
        var showsReader by mutableStateOf(true)
        play { if (showsReader) BibleReader(bibleReference = genesis1, audioMode = audioMode) }

        listOf(BibleReaderAudioMode.Lyrics, BibleReaderAudioMode.Drawer).forEach { mode ->
            audioMode = mode
            showsReader = true
            composeTestRule.waitForIdle()
            if (!transport.isAudible) composeTestRule.onNodeWithContentDescription("Play").performClick()
            composeTestRule.waitForIdle()
            assertTrue(transport.isAudible, "$mode")

            showsReader = false
            composeTestRule.waitForIdle()

            assertNull(transport.state.value.activeOwnerId, "$mode")
        }
    }

    @Test
    fun `rotating the screen leaves the audio playing and Lyrics open`() {
        play(reader(BibleReaderAudioMode.Lyrics))

        rotate(BibleReaderAudioMode.Lyrics)

        assertLyricsOpen()
        assertTrue(transport.isAudible)
        assertEquals(1, transport.plays.size)
    }

    @Test
    fun `rotating the screen leaves the audio playing and the drawer open`() {
        play(reader(BibleReaderAudioMode.Drawer))

        rotate(BibleReaderAudioMode.Drawer)

        assertDrawerOpen()
        assertTrue(transport.isAudible)
        assertEquals(1, transport.plays.size)
    }

    private fun toolbarButton(label: String) =
        composeTestRule.onNode(
            hasContentDescription(label) and !hasAnyAncestor(hasTestTag(READER_AUDIO_DRAWER_TAG)),
        )

    private fun verse(number: Int) = composeTestRule.onNodeWithText("Verse text $number.", substring = true)

    private fun playTo(verse: Int) {
        transport.tick((verse - 1L) * VERSE_MILLIS)
        composeTestRule.waitForIdle()
    }

    private fun goBack() {
        composeTestRule.onNodeWithContentDescription("Back").performClick()
        composeTestRule.waitForIdle()
    }

    /** Makes every chapter sixty short verses long, each read for [VERSE_MILLIS]. */
    private fun useLongChapters() {
        verseCount = 60
        chapterHtml =
            (1..verseCount).joinToString(separator = "", prefix = "<div>", postfix = "</div>") {
                """<div class="p"><span class="yv-v" v="$it"></span>Verse text $it.</div>"""
            }
    }

    private fun swipeTextUp() {
        composeTestRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(durationMillis = 2_000) }
        composeTestRule.waitForIdle()
    }

    /** Plays a long chapter to verse 20 in the drawer, then scrolls that verse out of view. */
    private fun playAndScrollAway() {
        useLongChapters()
        play(reader(BibleReaderAudioMode.Drawer))
        playTo(20)
        verse(20).assertIsDisplayed()
        swipeTextUp()
        verse(20).assertDoesNotExist()
    }

    private fun chooseGenesis2InReferences() {
        composeTestRule.onNodeWithText("GEN 1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("GEN 2").assertIsDisplayed()
    }

    /** The first verse the reader has in the middle of the text, and where it is. */
    private fun readingPlace() =
        (1..verseCount)
            .filter {
                composeTestRule
                    .onAllNodesWithText("Verse text $it.", substring = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.let { visible -> visible[visible.size / 2] }
            .let { it to verse(it).getUnclippedBoundsInRoot() }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `text scrolled away from the narration stays put after a rotation and after each other screen`() {
        mockkObject(YouVersionApi)
        coEvery { YouVersionApi.hasValidToken() } returns true
        try {
            playAndScrollAway()
            val place = readingPlace()
            val visits =
                listOf<Pair<String, () -> Unit>>(
                    "rotation" to { rotate(BibleReaderAudioMode.Drawer) },
                    "Versions" to {
                        composeTestRule.onNodeWithText("NIV").performClick()
                        composeTestRule.onNodeWithText("Bible Versions").assertIsDisplayed()
                        goBack()
                    },
                    "References" to {
                        composeTestRule.onNodeWithText("GEN 1").performClick()
                        composeTestRule.onNodeWithText("Books").assertIsDisplayed()
                        goBack()
                    },
                    "Fonts" to {
                        composeTestRule.onNodeWithContentDescription("More").performClick()
                        composeTestRule.onNodeWithText("Fonts & Settings").performClick()
                        composeTestRule.onNodeWithTag("font_display_button").performClick()
                        composeTestRule.onNodeWithText("Font").assertIsDisplayed()
                        goBack()
                    },
                )

            visits.forEachIndexed { index, (name, visit) ->
                visit()
                playTo(21 + index)

                assertEquals(place, readingPlace(), name)
            }

            composeTestRule
                .onNode(
                    hasContentDescription("Verse 25") and hasAnyAncestor(hasTestTag(READER_AUDIO_DRAWER_TAG)),
                ).performClick()
            composeTestRule.waitForIdle()
            verse(25).assertIsDisplayed()
        } finally {
            unmockkObject(YouVersionApi)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a chapter chosen in References is followed although the last one was scrolled away from the narration`() {
        playAndScrollAway()

        chooseGenesis2InReferences()

        assertEquals(BibleReference(genesis1.versionId, "GEN", 2), transport.plays.last().reference)
        verse(1).assertIsDisplayed()
        playTo(40)
        verse(40).assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `without audio, a chapter chosen in References opens at its top although the last one was scrolled down`() {
        useLongChapters()
        showInActivity(reader(BibleReaderAudioMode.Drawer))
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Verse text 1.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        swipeTextUp()
        verse(1).assertDoesNotExist()

        chooseGenesis2InReferences()

        verse(1).assertIsDisplayed()
        assertTrue(transport.plays.isEmpty())
    }
}
