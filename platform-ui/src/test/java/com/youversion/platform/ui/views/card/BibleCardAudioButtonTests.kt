package com.youversion.platform.ui.views.card

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class BibleCardAudioButtonTests {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val diameterDp = 40f
    private val ringRadiusDp = 19f

    private var readerButtonColor: Color = Color.Unspecified
    private var readerTextColor: Color = Color.Unspecified

    private fun setButton(
        showsPause: Boolean = false,
        progress: Float? = null,
        audioOptions: BibleCardAudioOptions = BibleCardAudioOptions(),
        onClick: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            ReaderColors()
            BibleCardAudioButton(
                showsPause = showsPause,
                progress = progress,
                audioOptions = audioOptions,
                onClick = onClick,
            )
        }
    }

    @Composable
    private fun ReaderColors() {
        BibleReaderMaterialTheme {
            readerButtonColor = BibleReaderTheme.colorScheme.buttonSecondary
            readerTextColor = BibleReaderTheme.colorScheme.textPrimary
        }
    }

    private fun button() = composeTestRule.onNodeWithTag(BIBLE_CARD_AUDIO_BUTTON_TAG)

    /** The color at an offset in dp from the circle's center. */
    private fun colorAt(
        xFromCenterDp: Float,
        yFromCenterDp: Float,
    ): Color {
        composeTestRule.waitForIdle()
        val bounds = button().fetchSemanticsNode().boundsInWindow
        val view = composeTestRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val density = composeTestRule.density.density
        val circleCenterX = bounds.right - diameterDp / 2 * density
        val circleCenterY = bounds.center.y
        val x = (circleCenterX + xFromCenterDp * density).toInt()
        val y = (circleCenterY + yFromCenterDp * density).toInt()
        return Color(bitmap.getPixel(x, y))
    }

    private fun ringColorAt(degreesClockwiseFromTop: Float): Color {
        val radians = Math.toRadians(degreesClockwiseFromTop.toDouble() - 90)
        return colorAt((ringRadiusDp * cos(radians)).toFloat(), (ringRadiusDp * sin(radians)).toFloat())
    }

    private fun assertColor(
        expected: Color,
        actual: Color,
    ) {
        val isClose =
            abs(expected.red - actual.red) < 0.03f &&
                abs(expected.green - actual.green) < 0.03f &&
                abs(expected.blue - actual.blue) < 0.03f
        assertTrue(isClose, "Expected $expected but was $actual")
    }

    private val fillPointX = -14f
    private val playIconPointX = 1f
    private val pauseIconPointX = -2.7f

    @Test
    fun `a Play button announces Play with no progress`() {
        setButton()

        button()
            .assertContentDescriptionEquals("Play")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assertNull(button().fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun `a Pause button announces Pause and its progress as a percentage`() {
        setButton(showsPause = true, progress = 0.25f)

        button()
            .assertContentDescriptionEquals("Pause")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playback progress 25%"))
    }

    @Test
    fun `tapping the button calls onClick`() {
        var clicks = 0
        setButton(onClick = { clicks++ })

        button().performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun `the touch target is at least 48dp`() {
        setButton()

        button().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `default colors match the version picker in a light theme`() {
        setButton()

        assertColor(readerButtonColor, colorAt(fillPointX, 0f))
        assertColor(readerTextColor, colorAt(playIconPointX, 0f))
    }

    @Test
    @Config(qualifiers = "night")
    fun `default colors match the version picker in a dark theme`() {
        setButton(showsPause = true)

        assertColor(readerButtonColor, colorAt(fillPointX, 0f))
        assertColor(readerTextColor, colorAt(pauseIconPointX, 0f))
    }

    @Test
    fun `a custom background with no foreground draws a white icon`() {
        setButton(audioOptions = BibleCardAudioOptions(buttonBackgroundColor = Color(0xFF3F51B5)))

        assertColor(Color(0xFF3F51B5), colorAt(fillPointX, 0f))
        assertColor(Color.White, colorAt(playIconPointX, 0f))
    }

    @Test
    fun `custom colors style the button and its progress ring`() {
        setButton(
            showsPause = true,
            progress = 0.25f,
            audioOptions =
                BibleCardAudioOptions(
                    buttonBackgroundColor = Color(0xFF008080),
                    buttonForegroundColor = Color.Black,
                    progressColor = Color(0xFFFFC551),
                    progressTrackColor = Color.Gray,
                ),
        )

        assertColor(Color(0xFF008080), colorAt(fillPointX, 0f))
        assertColor(Color.Black, colorAt(pauseIconPointX, 0f))
        assertColor(Color(0xFFFFC551), ringColorAt(45f))
        assertColor(Color.Gray, ringColorAt(180f))
    }

    @Test
    fun `progress fills the ring clockwise from the top in YouVersion orange over a light gray track`() {
        setButton(showsPause = true, progress = 0.25f)

        assertColor(Color(0xFFF23B22), ringColorAt(10f))
        assertColor(Color(0xFFF23B22), ringColorAt(80f))
        assertColor(Color(0xFFE0DEDE), ringColorAt(135f))
        assertColor(Color(0xFFE0DEDE), ringColorAt(315f))
    }

    @Test
    @Config(qualifiers = "night")
    fun `the default track is dark gray in a dark theme`() {
        setButton(showsPause = true, progress = 0.25f)

        assertColor(Color(0xFF4F4D4D), ringColorAt(180f))
    }

    @Test
    fun `no ring is drawn without progress`() {
        setButton(showsPause = true)

        composeTestRule.runOnIdle { }
        assertColor(readerButtonColor, ringColorAt(45f))
        assertColor(readerButtonColor, ringColorAt(180f))
    }

    private fun setAnimatedButton(isReduceMotionOn: Boolean): (Float) -> Unit {
        var progress by mutableStateOf(0f)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides isReduceMotionOn) {
                BibleCardAudioButton(
                    showsPause = true,
                    progress = progress,
                    audioOptions = BibleCardAudioOptions(),
                    onClick = {},
                )
            }
        }
        return { progress = it }
    }

    @Test
    fun `progress snaps when Reduce Motion is on`() {
        val setProgress = setAnimatedButton(isReduceMotionOn = true)
        composeTestRule.mainClock.autoAdvance = false

        setProgress(0.5f)
        repeat(3) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }

        assertColor(Color(0xFFF23B22), ringColorAt(135f))
    }

    @Test
    fun `progress animates when Reduce Motion is off`() {
        val setProgress = setAnimatedButton(isReduceMotionOn = false)
        composeTestRule.mainClock.autoAdvance = false

        setProgress(0.5f)
        repeat(3) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }

        assertColor(Color(0xFFE0DEDE), ringColorAt(135f))

        composeTestRule.mainClock.advanceTimeBy(500)

        assertColor(Color(0xFFF23B22), ringColorAt(135f))
    }
}
