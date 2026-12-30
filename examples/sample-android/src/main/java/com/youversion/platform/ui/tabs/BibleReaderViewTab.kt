package com.youversion.platform.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.reader.BibleReader
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.BibleReaderVerseAction
import com.youversion.platform.reader.FontDefinition
import com.youversion.platform.reader.FontDefinitionProvider
import com.youversion.platform.ui.components.SampleBottomBar
import com.youversion.platform.ui.components.SampleDestination
import com.youversion.platform.ui.theme.CormorantGaramond
import com.youversion.platform.ui.theme.Tinos
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The height of the reader's chapter button (a 48dp pill with 4dp padding), which sits just above the bottom bar.
 *
 * shortcut: the reader does not expose the button's size, so this is measured from the running app; read it from the
 * SDK if it ever exposes one.
 */
private val chapterButtonHeight = 56.dp

/** Offers every narrator for a chapter, with the plain readings before the dramatized ones. */
private val plainReadingsFirst: AudioBibleSelection = { _, audioBibles -> audioBibles.sortedBy { it.isDramatized } }

/**
 * The Bible tab, showing the SDK's Bible reader with the sample's fonts.
 *
 * The reader hosts the bottom bar inside its own bar and theme. The bar keeps the sample's theme, and paints its
 * background past its own edges so the reader bar's background and small inset match the sample's surface colour.
 * The custom verse action's snackbar sits just above the reader's chapter button, which rests on that bar, or on the
 * system navigation bar once the reader hides its bar on scroll.
 *
 * The reader plays the chapter's Audio Bible in [audioMode], preferring a plain reading over a dramatized one.
 *
 * @param bibleReference The passage to open, or null to restore the last-read passage.
 * @param audioMode How the reader presents the audio, which the user picks in the Examples tab.
 * @param onDestinationClick Called when the user picks a tab in the bottom bar.
 */
@Composable
fun BibleReaderViewTab(
    bibleReference: BibleReference?,
    audioMode: BibleReaderAudioMode,
    onDestinationClick: (SampleDestination) -> Unit,
) {
    val fontDefinitionProvider =
        object : FontDefinitionProvider {
            override fun fonts(): List<FontDefinition> =
                listOf(
                    FontDefinition("Tinos", Tinos),
                    FontDefinition("Cormorant Garamond", CormorantGaramond),
                )
        }
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val navigationBars = WindowInsets.navigationBars
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var readerBottom by remember { mutableFloatStateOf(0f) }
    var bottomBarTop by remember { mutableFloatStateOf(0f) }
    val customAction =
        remember(scope) {
            BibleReaderVerseAction(
                id = "custom_action",
                label = "CustomAction",
                icon = Icons.Outlined.CropSquare,
            ) { references ->
                snackbarHostState.currentSnackbarData?.dismiss()
                scope.launch {
                    snackbarHostState.showSnackbar("CustomAction: ${references.joinToString { it.asUSFM }}")
                }
            }
        }

    Box(modifier = Modifier.onGloballyPositioned { readerBottom = it.boundsInWindow().bottom }) {
        BibleReader(
            bibleReference = bibleReference,
            fontDefinitionProvider = fontDefinitionProvider,
            verseActions = BibleReaderVerseAction.defaults + customAction,
            audioBibleSelection = plainReadingsFirst,
            audioMode = audioMode,
            bottomBar = {
                MaterialTheme(colorScheme = colorScheme, typography = typography) {
                    Box(
                        modifier =
                            Modifier
                                .onGloballyPositioned {
                                    val bounds = it.boundsInWindow()
                                    bottomBarTop = if (bounds.isEmpty) readerBottom else bounds.top
                                }.drawBehind {
                                    drawRect(
                                        color = colorScheme.surface,
                                        topLeft = Offset(-size.width, -size.height),
                                        size = Size(size.width * 3, size.height * 3),
                                    )
                                },
                    ) {
                        SampleBottomBar(
                            currentDestination = SampleDestination.Reader,
                            onDestinationClick = onDestinationClick,
                        )
                    }
                }
            },
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset {
                        val barHeight =
                            (readerBottom - bottomBarTop).coerceAtLeast(navigationBars.getBottom(this).toFloat())
                        IntOffset(x = 0, y = -(barHeight.roundToInt() + chapterButtonHeight.roundToPx()))
                    },
        )
    }
}
