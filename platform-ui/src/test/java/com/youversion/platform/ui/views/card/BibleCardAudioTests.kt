package com.youversion.platform.ui.views.card

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleBook
import com.youversion.platform.core.bibles.models.BibleChapter
import com.youversion.platform.core.bibles.models.BibleVerse
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.languages.domain.LanguageRepository
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackController
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackPhase
import com.youversion.platform.ui.views.audio.BibleAudioTransport
import com.youversion.platform.ui.views.audio.FakeBibleAudioPlayerFactory
import com.youversion.platform.ui.views.audio.audioBible
import com.youversion.platform.ui.views.audio.audioBiblePage
import com.youversion.platform.ui.views.audio.audioChapter
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import io.mockk.coEvery
import io.mockk.coVerify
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
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class BibleCardAudioTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val versionRepository = mockk<BibleVersionRepository>(relaxed = true)
    private val chapterRepository = mockk<BibleChapterRepository>()
    private val audioBiblesApi = mockk<AudioBiblesApi>()
    private val playerFactory = FakeBibleAudioPlayerFactory()
    private val playbackController = BibleAudioPlaybackController(playerFactory)
    private val callbacks = mutableListOf<String>()

    private val genesis1v1 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 1)
    private val genesis1v2 = BibleReference(versionId = 1, bookUSFM = "GEN", chapter = 1, verse = 2)

    private val testBibleVersion =
        BibleVersion(
            id = 1,
            abbreviation = "KJV",
            localizedAbbreviation = "KJV",
            copyright = "© Test",
            books =
                listOf(
                    BibleBook(
                        id = "GEN",
                        title = "Genesis",
                        fullTitle = null,
                        abbreviation = "Gen",
                        canon = "old_testament",
                        chapters =
                            listOf(
                                BibleChapter(
                                    id = "1",
                                    passageId = null,
                                    title = null,
                                    verses = listOf(BibleVerse(id = "1", passageId = null, title = null)),
                                ),
                            ),
                    ),
                ),
        )

    @Before
    fun setUp() {
        mockkObject(BibleVersionRendering)
        coEvery {
            BibleVersionRendering.textBlocks(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns emptyList()
        coEvery { versionRepository.version(any()) } returns testBibleVersion
        coEvery { chapterRepository.chapter(any()) } returns "<div></div>"
        coEvery { audioBiblesApi.audioBibles(versionId = 1, pageSize = 99, pageToken = null) } returns
            audioBiblePage(audioBible("kjv", versionId = 1))
        coEvery { audioBiblesApi.chapter("kjv", "GEN", "1") } returns
            audioChapter(
                url = "https://example.test/kjv.mp3",
                timings = listOf(AudioBibleTiming("GEN.1.1", 200, 3_000), AudioBibleTiming("GEN.1.2", 3_000, 6_000)),
            )

        PlatformKoinGraph.start(
            listOf(
                module {
                    single { versionRepository }
                    single { chapterRepository }
                    single { mockk<LanguageRepository>(relaxed = true) }
                    single { BibleHighlightsRepository(api = mockk(relaxed = true)) }
                    single { audioBiblesApi }
                    single { playbackController }
                },
            ),
        )
    }

    @After
    fun tearDown() {
        PlatformKoinGraph.stop()
        unmockkObject(BibleVersionRendering)
    }

    private val audioButton
        get() = composeTestRule.onNodeWithTag(BIBLE_CARD_AUDIO_BUTTON_TAG)

    private fun audioOptions(name: String = "card"): BibleCardAudioOptions =
        BibleCardAudioOptions(
            onPlaybackStarted = { callbacks += "$name started" },
            onPlaybackStopped = { callbacks += "$name stopped" },
        )

    private fun waitForAudioButtons(count: Int = 1) {
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag(BIBLE_CARD_AUDIO_BUTTON_TAG).fetchSemanticsNodes().size == count
        }
    }

    private fun startPlaying() {
        audioButton.performClick()
        composeTestRule.runOnIdle { playerFactory.latest.listener.onPlaying() }
        composeTestRule.waitForIdle()
    }

    private val state: BibleAudioTransport.State
        get() = playbackController.state.value

    @Test
    fun `no audio button or lookup without audio options`() {
        composeTestRule.setContent {
            MaterialTheme { BibleCard(reference = genesis1v1, version = testBibleVersion) }
        }
        composeTestRule.waitForIdle()

        audioButton.assertDoesNotExist()
        coVerify(exactly = 0) { audioBiblesApi.audioBibles(any(), any(), any(), any()) }
    }

    @Test
    fun `the audio button appears once a recording times the passage`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = BibleCardAudioOptions())
            }
        }

        waitForAudioButtons()
        audioButton.assertIsDisplayed().assertContentDescriptionEquals("Play")
    }

    @Test
    fun `no audio button when no recording times the passage`() {
        coEvery { audioBiblesApi.audioBibles(versionId = 1, pageSize = 99, pageToken = null) } returns audioBiblePage()

        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = BibleCardAudioOptions())
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { coVerify { audioBiblesApi.audioBibles(any(), any(), any(), any()) } }.isSuccess
        }
        composeTestRule.waitForIdle()

        audioButton.assertDoesNotExist()
    }

    @Test
    fun `no audio button for a passage the version does not have`() {
        val emptyVersion = BibleVersion(id = 1, abbreviation = "KJV", books = emptyList())
        coEvery { versionRepository.version(any()) } returns emptyVersion

        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(reference = genesis1v1, version = emptyVersion, audioOptions = BibleCardAudioOptions())
            }
        }
        composeTestRule.waitForIdle()

        audioButton.assertDoesNotExist()
        coVerify(exactly = 0) { audioBiblesApi.audioBibles(any(), any(), any(), any()) }
    }

    @Test
    fun `an audio Bible selection chooses the recordings the card may play`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(
                    reference = genesis1v1,
                    version = testBibleVersion,
                    audioOptions = BibleCardAudioOptions(),
                    audioBibleSelection = { _, _ -> emptyList() },
                )
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { coVerify { audioBiblesApi.audioBibles(any(), any(), any(), any()) } }.isSuccess
        }
        composeTestRule.waitForIdle()

        audioButton.assertDoesNotExist()
    }

    @Test
    fun `tapping Play plays the passage and shows Pause with its progress`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = audioOptions())
            }
        }
        waitForAudioButtons()

        startPlaying()
        composeTestRule.runOnIdle { playerFactory.latest.listener.onPositionChanged(1_500) }

        assertEquals(0L, playerFactory.latest.clip.startMilliseconds)
        assertEquals(3_000L, playerFactory.latest.clip.endMilliseconds)
        audioButton
            .assertContentDescriptionEquals("Pause")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playback progress 50%"))
        assertEquals(listOf("card started"), callbacks)

        audioButton.performClick()

        audioButton.assertContentDescriptionEquals("Play")
        assertEquals(BibleAudioPlaybackPhase.Paused, state.phase)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `playing another card stops the first`() {
        composeTestRule.setContent {
            MaterialTheme {
                Column {
                    BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = audioOptions("first"))
                    BibleCard(reference = genesis1v2, version = testBibleVersion, audioOptions = audioOptions("second"))
                }
            }
        }
        waitForAudioButtons(count = 2)
        val buttons = composeTestRule.onAllNodesWithTag(BIBLE_CARD_AUDIO_BUTTON_TAG)

        buttons[0].performClick()
        composeTestRule.runOnIdle { playerFactory.latest.listener.onPlaying() }
        buttons[1].performClick()
        composeTestRule.waitForIdle()

        buttons[0].assertContentDescriptionEquals("Play")
        buttons[1].assertContentDescriptionEquals("Pause")
        assertEquals(listOf("first started", "first stopped"), callbacks)
        assertEquals(3_000L, playerFactory.latest.clip.startMilliseconds)
    }

    @Test
    fun `a card that leaves the composition stops its audio`() {
        var isShowingCard by mutableStateOf(true)
        composeTestRule.setContent {
            MaterialTheme {
                if (isShowingCard) {
                    BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = audioOptions())
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        isShowingCard = false
        composeTestRule.waitForIdle()

        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `inside a playback scope a card can leave while its audio plays until the scope ends`() {
        var isShowingCard by mutableStateOf(true)
        var isShowingScope by mutableStateOf(true)
        composeTestRule.setContent {
            MaterialTheme {
                if (isShowingScope) {
                    BibleCardAudioPlaybackScope {
                        if (isShowingCard) {
                            BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = audioOptions())
                        }
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        isShowingCard = false
        composeTestRule.waitForIdle()

        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)

        isShowingScope = false
        composeTestRule.waitForIdle()

        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `a card that leaves a playback scope completes with its latest callbacks`() {
        var callbackName by mutableStateOf("first")
        var isShowingCard by mutableStateOf(true)
        composeTestRule.setContent {
            MaterialTheme {
                BibleCardAudioPlaybackScope {
                    if (isShowingCard) {
                        BibleCard(
                            reference = genesis1v1,
                            version = testBibleVersion,
                            audioOptions = audioOptions(callbackName),
                        )
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        callbackName = "returned"
        composeTestRule.waitForIdle()
        isShowingCard = false
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { playerFactory.latest.listener.onCompleted() }
        composeTestRule.waitForIdle()

        assertEquals(BibleAudioPlaybackPhase.Idle, state.phase)
        assertEquals(listOf("first started", "returned stopped"), callbacks)
        coVerify(exactly = 1) { audioBiblesApi.audioBibles(versionId = 1, pageSize = 99, pageToken = null) }
    }

    @Test
    fun `inside a playback scope a card that scrolls back keeps playing`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCardAudioPlaybackScope {
                    LazyColumn(modifier = Modifier.height(240.dp)) {
                        item {
                            BibleCard(
                                reference = genesis1v1,
                                version = testBibleVersion,
                                audioOptions = audioOptions(),
                            )
                        }
                        items(40) { index ->
                            Text(
                                text = "Row $index",
                                modifier = Modifier.height(80.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        composeTestRule.waitForIdle()
        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)

        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        composeTestRule.waitForIdle()

        audioButton.assertContentDescriptionEquals("Pause")
        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
        assertEquals(listOf("card started"), callbacks)
    }

    @Test
    fun `inside a playback scope scrolling to another card keeps the first playing`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCardAudioPlaybackScope {
                    LazyColumn(modifier = Modifier.height(120.dp)) {
                        item {
                            BibleCard(
                                reference = genesis1v1,
                                version = testBibleVersion,
                                audioOptions = audioOptions("first"),
                                modifier = Modifier.height(400.dp),
                            )
                        }
                        item {
                            BibleCard(
                                reference = genesis1v2,
                                version = testBibleVersion,
                                audioOptions = audioOptions("second"),
                                modifier = Modifier.height(400.dp),
                            )
                        }
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        composeTestRule.waitForIdle()

        assertEquals(BibleAudioPlaybackPhase.Playing, state.phase)
        assertEquals(listOf("first started"), callbacks)
    }

    @Test
    fun `replacing a keyed passage inside a playback scope stops the old audio`() {
        var reference by mutableStateOf(genesis1v1)
        composeTestRule.setContent {
            MaterialTheme {
                BibleCardAudioPlaybackScope {
                    LazyColumn {
                        item(key = reference.asUSFM) {
                            BibleCard(
                                reference = reference,
                                version = testBibleVersion,
                                audioOptions = audioOptions(),
                            )
                        }
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        reference = genesis1v2
        composeTestRule.waitForIdle()
        waitForAudioButtons()

        audioButton.assertContentDescriptionEquals("Play")
        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `a cleared stop callback does not run`() {
        var onStopped by mutableStateOf<(() -> Unit)?>({ callbacks += "stopped" })
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(
                    reference = genesis1v1,
                    version = testBibleVersion,
                    audioOptions =
                        BibleCardAudioOptions(
                            onPlaybackStarted = { callbacks += "started" },
                            onPlaybackStopped = onStopped,
                        ),
                )
            }
        }
        waitForAudioButtons()
        startPlaying()

        onStopped = null
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { playerFactory.latest.listener.onCompleted() }
        composeTestRule.waitForIdle()

        assertEquals(listOf("started"), callbacks)
    }

    @Test
    fun `a card that scrolls back stops with the callbacks from its return`() {
        var usesReturnedCallbacks by mutableStateOf(false)
        composeTestRule.setContent {
            val stopped =
                if (usesReturnedCallbacks) {
                    ({ callbacks += "returned stopped" })
                } else {
                    (
                        {
                            callbacks +=
                                "first stopped"
                        }
                    )
                }
            MaterialTheme {
                BibleCardAudioPlaybackScope {
                    LazyColumn(modifier = Modifier.height(240.dp)) {
                        item {
                            BibleCard(
                                reference = genesis1v1,
                                version = testBibleVersion,
                                audioOptions =
                                    BibleCardAudioOptions(
                                        onPlaybackStarted = { callbacks += "started" },
                                        onPlaybackStopped = stopped,
                                    ),
                            )
                        }
                        items(40) { index ->
                            Text(
                                text = "Row $index",
                                modifier = Modifier.height(80.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        composeTestRule.waitForIdle()
        usesReturnedCallbacks = true
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle { playerFactory.latest.listener.onCompleted() }
        composeTestRule.waitForIdle()

        assertEquals(BibleAudioPlaybackPhase.Idle, state.phase)
        assertEquals(listOf("started", "returned stopped"), callbacks)
    }

    private fun stopScreenWhilePlaying(isScoped: Boolean) {
        val lifecycleOwner =
            object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry.createUnsafe(this)
            }
        lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                MaterialTheme {
                    if (isScoped) {
                        BibleCardAudioPlaybackScope {
                            BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = audioOptions())
                        }
                    } else {
                        BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = audioOptions())
                    }
                }
            }
        }
        waitForAudioButtons()
        startPlaying()

        composeTestRule.runOnIdle { lifecycleOwner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a card's audio stops when its screen stops`() {
        stopScreenWhilePlaying(isScoped = false)

        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `a scope's audio stops when its screen stops`() {
        stopScreenWhilePlaying(isScoped = true)

        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `replacing the passage stops its audio`() {
        var reference by mutableStateOf(genesis1v1)
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(reference = reference, version = testBibleVersion, audioOptions = audioOptions())
            }
        }
        waitForAudioButtons()
        startPlaying()

        reference = genesis1v2
        composeTestRule.waitForIdle()

        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `turning audio off stops it and still reports the stop`() {
        var options: BibleCardAudioOptions? by mutableStateOf(audioOptions())
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(reference = genesis1v1, version = testBibleVersion, audioOptions = options)
            }
        }
        waitForAudioButtons()
        startPlaying()

        options = null
        composeTestRule.waitForIdle()

        audioButton.assertDoesNotExist()
        assertNull(state.activeOwnerId)
        assertEquals(listOf("card started", "card stopped"), callbacks)
    }

    @Test
    fun `the audio button keeps a 48dp target 8dp before the version picker`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(
                    reference = genesis1v1,
                    version = testBibleVersion,
                    showVersionPicker = true,
                    audioOptions = BibleCardAudioOptions(),
                    modifier = Modifier.width(360.dp),
                )
            }
        }
        waitForAudioButtons()

        audioButton.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val buttonRight = audioButton.fetchSemanticsNode().boundsInRoot.right
        val pickerLeft =
            composeTestRule
                .onNodeWithTag(
                    "bible_card_version_picker",
                ).fetchSemanticsNode()
                .boundsInRoot.left
        with(composeTestRule.density) { assertEquals(8.dp.toPx(), pickerLeft - buttonRight, absoluteTolerance = 0.5f) }
    }

    @Test
    fun `a long reference leaves room for the controls`() {
        composeTestRule.setContent {
            MaterialTheme {
                BibleCard(
                    reference = genesis1v1,
                    version = testBibleVersion,
                    fontSize = 40.sp,
                    showVersionPicker = true,
                    audioOptions = BibleCardAudioOptions(),
                    modifier = Modifier.width(120.dp),
                )
            }
        }
        waitForAudioButtons()

        composeTestRule.onNode(hasTestTag("bible_card_version_picker")).assertIsDisplayed()
        audioButton.assertIsDisplayed()
    }
}
