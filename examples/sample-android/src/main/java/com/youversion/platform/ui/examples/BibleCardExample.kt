package com.youversion.platform.ui.examples

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.ui.components.SampleBottomBar
import com.youversion.platform.ui.components.SampleDestination
import com.youversion.platform.ui.views.card.BibleCard
import com.youversion.platform.ui.views.card.BibleCardAudioOptions
import com.youversion.platform.ui.views.card.BibleCardAudioPlaybackScope

private const val NIV_VERSION_ID = 111

private val preferAnglicisedNiv: AudioBibleSelection = { reference, audioBibles ->
    if (reference.versionId == NIV_VERSION_ID) {
        audioBibles.filter { !it.isDramatized && it.title.contains("Anglicised", ignoreCase = true) }
    } else {
        audioBibles
    }
}

/**
 * Shows Bible cards that play their passage's audio, in a list that keeps audio playing while a card scrolls away.
 *
 * @param onDestinationClick Called when the user picks a tab in the bottom bar.
 * @param onBack Called when the user taps the back arrow.
 */
@Composable
fun BibleCardExample(
    onDestinationClick: (SampleDestination) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            ExampleTopBar(
                title = "Card",
                onBack = onBack,
            )
        },
        bottomBar = {
            SampleBottomBar(
                currentDestination = SampleDestination.Examples,
                onDestinationClick = onDestinationClick,
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        BibleCardAudioPlaybackScope {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(32.dp),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp),
            ) {
                item {
                    BibleCard(
                        reference =
                            BibleReference(
                                versionId = NIV_VERSION_ID,
                                bookUSFM = "JHN",
                                chapter = 1,
                                verse = 1,
                            ),
                        fontSize = 18.sp,
                        audioOptions = BibleCardAudioOptions(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "Anglicised NIV audio", style = MaterialTheme.typography.labelSmall)
                        BibleCard(
                            reference =
                                BibleReference(versionId = NIV_VERSION_ID, bookUSFM = "JHN", chapter = 1, verse = 1),
                            fontSize = 18.sp,
                            showVersionPicker = true,
                            audioOptions = BibleCardAudioOptions(),
                            audioBibleSelection = preferAnglicisedNiv,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item {
                    BibleCard(
                        reference =
                            BibleReference(
                                versionId = NIV_VERSION_ID,
                                bookUSFM = "MAT",
                                chapter = 1,
                                verse = 23,
                            ),
                        fontSize = 18.sp,
                        showVersionPicker = true,
                        audioOptions = BibleCardAudioOptions(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    BibleCard(
                        reference =
                            BibleReference(
                                versionId = NIV_VERSION_ID,
                                bookUSFM = "MAT",
                                chapter = 1,
                                verse = 24,
                            ),
                        fontSize = 18.sp,
                        showVersionPicker = true,
                        audioOptions =
                            BibleCardAudioOptions(
                                buttonBackgroundColor = Color(0xFF008080),
                                buttonForegroundColor = Color.Black,
                                progressColor = Color(0xFFFFC551),
                                progressTrackColor = Color.Gray,
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    BibleCard(
                        reference =
                            BibleReference(
                                versionId = NIV_VERSION_ID,
                                bookUSFM = "JHN",
                                chapter = 3,
                                verse = 16,
                            ),
                        fontSize = 18.sp,
                        audioOptions = BibleCardAudioOptions(buttonBackgroundColor = Color(0xFF3F51B5)),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    BibleCard(
                        reference =
                            BibleReference(
                                versionId = NIV_VERSION_ID,
                                bookUSFM = "GEN",
                                chapter = 1,
                                verseStart = 8,
                                verseEnd = 9,
                            ),
                        fontSize = 18.sp,
                        showVersionPicker = true,
                        audioOptions = BibleCardAudioOptions(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun Preview_BibleCardExample() {
    MaterialTheme {
        Surface {
            BibleCardExample(onDestinationClick = {}, onBack = {})
        }
    }
}
