package com.youversion.platform.reader

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleIntroRepository
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.domain.Storage
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.reader.audio.FakeBibleAudioTransport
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
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class BibleReaderAudioModeTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val transport = FakeBibleAudioTransport()

    private val catalog = PaginatedResponse(data = listOf(audioBible("a"), audioBible("b")), nextPageToken = null)

    private val audioBiblesApi =
        mockk<AudioBiblesApi> {
            coEvery { audioBibles(versionId = any(), pageSize = any(), pageToken = null) } returns catalog
            coEvery { chapter(any(), any(), any()) } answers {
                AudioBibleChapter(
                    id = firstArg(),
                    passageId = "GEN.1",
                    durationMilliseconds = 6_000,
                    playbackSources = listOf(AudioBiblePlaybackSource("https://example.test/a.mp3", "mp3")),
                    timings = null,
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
                    single<Storage> { mockk(relaxed = true) }
                    single {
                        mockk<BibleVersionRepository>(relaxed = true) {
                            coEvery { version(any()) } returns testVersion
                            coEvery { permittedVersionsListing() } returns listOf(testVersion)
                            coEvery { fullVersions(any()) } returns listOf(testVersion)
                        }
                    }
                    single {
                        mockk<BibleChapterRepository>(relaxed = true) {
                            coEvery { chapter(any()) } returns
                                """<div><div class="p"><span class="yv-v" v="1"></span>In the beginning</div></div>"""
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

    private fun play(reader: @Composable () -> Unit) {
        composeTestRule.setContent(reader)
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
}
