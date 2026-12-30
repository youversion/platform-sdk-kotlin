package com.youversion.platform.reader.audio

import com.youversion.platform.reader.BibleReaderAudioMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ReadAlongOverlayTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun barLeft(isVersionRightToLeft: Boolean): Float =
        readAlongBarLeftPx(
            viewportWidthPx = 400f,
            horizontalMarginPx = 32f,
            barGapPx = 13f,
            barWidthPx = 3f,
            isVersionRightToLeft = isVersionRightToLeft,
        )

    @Test
    fun `the bar sits the gap before the text's leading edge, on the left or the right`() {
        assertEquals(16f, barLeft(isVersionRightToLeft = false))
        assertEquals(381f, barLeft(isVersionRightToLeft = true))
    }

    private fun session(
        audioMode: BibleReaderAudioMode = BibleReaderAudioMode.Drawer,
        block: ReaderLyricsFixture.(ReaderLyricsViewModel) -> Unit,
    ) = runTest(dispatcher) {
        val fixture = ReaderLyricsFixture(this)
        fixture.catalog(audioBible("a"))
        fixture.chapter("a", genesis1)
        fixture.block(fixture.viewModel(audioMode = audioMode))
    }

    @Test
    fun `an open drawer marks the verse playback is in, in its own chapter only`() =
        session { lyrics ->
            lyrics.openOn(genesis1)
            settle()

            val verse = assertNotNull(lyrics.state.value.readAlongVerse(genesis1))
            assertEquals(listOf(1), verse.references.map { it.verseStart })
            assertNull(lyrics.state.value.readAlongVerse(genesis2))
        }

    @Test
    fun `no verse is marked before a session, in Lyrics, or while the next chapter loads`() {
        session { lyrics ->
            lyrics.showInReader(genesis1)
            assertNull(lyrics.state.value.readAlongVerse(genesis1))

            lyrics.openOn(genesis1)
            settle()
            holdChapter("a", genesis2)
            lyrics.onAction(ReaderLyricsViewModel.Action.GoToAdjacentChapter(isNext = true))
            lyrics.followChapterRequests()
            assertNull(lyrics.state.value.readAlongVerse(genesis2))
        }
        session(audioMode = BibleReaderAudioMode.Lyrics) { lyrics ->
            lyrics.openOn(genesis1)
            settle()
            assertNull(lyrics.state.value.readAlongVerse(genesis1))
        }
    }

    @Test
    fun `a failed lookup marks no verse`() =
        session { lyrics ->
            lyrics.openOn(genesis1)
            settle()
            val held = holdChapter("a", genesis2)
            lyrics.onAction(ReaderLyricsViewModel.Action.GoToAdjacentChapter(isNext = true))
            lyrics.followChapterRequests()
            held.completeExceptionally(IllegalStateException("offline"))
            settle()

            assertIs<Media.Failed>(lyrics.active.media)
            assertNull(lyrics.state.value.readAlongVerse(genesis2))
        }

    @Test
    fun `a recording without timings marks no verse`() =
        session { lyrics ->
            chapter("a", genesis1, timings = null)
            lyrics.openOn(genesis1)
            settle()

            assertNull(lyrics.state.value.readAlongVerse(genesis1))
        }
}
