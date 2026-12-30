package com.youversion.platform.reader

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.audiobibles.models.AudioBibleSelection
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.audio.ReaderPassage
import com.youversion.platform.reader.audio.ReaderPassageHost
import com.youversion.platform.reader.audio.ReleaseOnLeave
import com.youversion.platform.reader.di.PlatformReaderKoinModule
import com.youversion.platform.reader.screens.bible.BibleScreen
import com.youversion.platform.reader.screens.fonts.FontsScreen
import com.youversion.platform.reader.screens.references.ReferencesScreen
import com.youversion.platform.reader.screens.references.ReferencesViewModel
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.views.audio.BibleAudioTransport
import com.youversion.platform.ui.views.versions.BibleVersionsViewModel
import com.youversion.platform.ui.views.versions.LanguagesScreen
import com.youversion.platform.ui.views.versions.VersionsScreen
import kotlinx.coroutines.flow.map
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.module.rememberKoinModules
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.parameter.parametersOf

/**
 * A complete Bible reader offering [verseActions] for a verse selection.
 *
 * The sign-in prompt a signed-out reader sees names the host app and shows its reason for asking, both of which come
 * from [YouVersionPlatformConfiguration.appName] and [YouVersionPlatformConfiguration.signInPromptMessage].
 *
 * [verseActions] has no default, so a call without it, including one whose trailing lambda is [bottomBar], keeps
 * resolving to the overload that offers the default actions.
 *
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 * @param verseActions The actions offered for a verse selection, in order. Leave out a built-in action to hide it,
 * add [BibleReaderVerseAction]s of the host app's own, or pass an empty list to show no action sheet. IDs must be
 * unique: a list that repeats one throws [IllegalArgumentException].
 */
@Composable
public fun BibleReader(
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    verseActions: List<BibleReaderVerseAction>,
    bottomBar: @Composable () -> Unit = {},
) {
    BibleReaderContent(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        verseActions = verseActions,
        audioMode = BibleReaderAudioMode.Lyrics,
        audioBibleSelection = null,
        bottomBar = bottomBar,
    )
}

/**
 * A complete Bible reader offering [verseActions] for a verse selection, whose Lyrics mode plays the recordings
 * [audioBibleSelection] chooses.
 *
 * The sign-in prompt a signed-out reader sees names the host app and shows its reason for asking, both of which come
 * from [YouVersionPlatformConfiguration.appName] and [YouVersionPlatformConfiguration.signInPromptMessage].
 *
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param verseActions The actions offered for a verse selection, in order. Leave out a built-in action to hide it,
 * add [BibleReaderVerseAction]s of the host app's own, or pass an empty list to show no action sheet. IDs must be
 * unique: a list that repeats one throws [IllegalArgumentException].
 * @param audioBibleSelection Chooses and orders the Audio Bibles that may play a chapter, given the chapter and the
 * version's whole catalog. The first that plays the chapter starts, and the rest are offered as other narrators.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 */
@Composable
public fun BibleReader(
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    verseActions: List<BibleReaderVerseAction>,
    audioBibleSelection: AudioBibleSelection,
    bottomBar: @Composable () -> Unit = {},
) {
    BibleReaderContent(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        verseActions = verseActions,
        audioMode = BibleReaderAudioMode.Lyrics,
        audioBibleSelection = audioBibleSelection,
        bottomBar = bottomBar,
    )
}

/**
 * A complete Bible reader offering the default verse actions, [BibleReaderVerseAction.defaults], whose Lyrics mode
 * plays the recordings [audioBibleSelection] chooses.
 *
 * The sign-in prompt a signed-out reader sees names the host app and shows its reason for asking, both of which come
 * from [YouVersionPlatformConfiguration.appName] and [YouVersionPlatformConfiguration.signInPromptMessage].
 *
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param audioBibleSelection Chooses and orders the Audio Bibles that may play a chapter, given the chapter and the
 * version's whole catalog. The first that plays the chapter starts, and the rest are offered as other narrators.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 */
@Composable
public fun BibleReader(
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    audioBibleSelection: AudioBibleSelection,
    bottomBar: @Composable () -> Unit = {},
) {
    BibleReaderContent(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        verseActions = BibleReaderVerseAction.defaults,
        audioMode = BibleReaderAudioMode.Lyrics,
        audioBibleSelection = audioBibleSelection,
        bottomBar = bottomBar,
    )
}

/**
 * A complete Bible reader offering the default verse actions, [BibleReaderVerseAction.defaults], whose Play button
 * presents the chapter's Audio Bible in [audioMode].
 *
 * The sign-in prompt a signed-out reader sees names the host app and shows its reason for asking, both of which come
 * from [YouVersionPlatformConfiguration.appName] and [YouVersionPlatformConfiguration.signInPromptMessage].
 *
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param audioMode Whether Play opens [BibleReaderAudioMode.Lyrics] or [BibleReaderAudioMode.Drawer].
 * @param audioBibleSelection Chooses and orders the Audio Bibles that may play a chapter, given the chapter and the
 * version's whole catalog. The first that plays the chapter starts, and the rest are offered as other narrators. When
 * null, the reader chooses.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 */
@Composable
public fun BibleReader(
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    audioMode: BibleReaderAudioMode,
    audioBibleSelection: AudioBibleSelection? = null,
    bottomBar: @Composable () -> Unit = {},
) {
    BibleReaderContent(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        verseActions = BibleReaderVerseAction.defaults,
        audioMode = audioMode,
        audioBibleSelection = audioBibleSelection,
        bottomBar = bottomBar,
    )
}

/**
 * A complete Bible reader offering [verseActions] for a verse selection, whose Play button presents the chapter's
 * Audio Bible in [audioMode].
 *
 * The sign-in prompt a signed-out reader sees names the host app and shows its reason for asking, both of which come
 * from [YouVersionPlatformConfiguration.appName] and [YouVersionPlatformConfiguration.signInPromptMessage].
 *
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param verseActions The actions offered for a verse selection, in order. Leave out a built-in action to hide it,
 * add [BibleReaderVerseAction]s of the host app's own, or pass an empty list to show no action sheet. IDs must be
 * unique: a list that repeats one throws [IllegalArgumentException].
 * @param audioMode Whether Play opens [BibleReaderAudioMode.Lyrics] or [BibleReaderAudioMode.Drawer].
 * @param audioBibleSelection Chooses and orders the Audio Bibles that may play a chapter, given the chapter and the
 * version's whole catalog. The first that plays the chapter starts, and the rest are offered as other narrators. When
 * null, the reader chooses.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 */
@Composable
public fun BibleReader(
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    verseActions: List<BibleReaderVerseAction>,
    audioMode: BibleReaderAudioMode,
    audioBibleSelection: AudioBibleSelection? = null,
    bottomBar: @Composable () -> Unit = {},
) {
    BibleReaderContent(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        verseActions = verseActions,
        audioMode = audioMode,
        audioBibleSelection = audioBibleSelection,
        bottomBar = bottomBar,
    )
}

@OptIn(KoinExperimentalAPI::class)
@Composable
private fun BibleReaderContent(
    bibleReference: BibleReference?,
    fontDefinitionProvider: FontDefinitionProvider?,
    verseActions: List<BibleReaderVerseAction>,
    audioMode: BibleReaderAudioMode,
    audioBibleSelection: AudioBibleSelection?,
    bottomBar: @Composable () -> Unit,
) {
    require(verseActions.distinctBy { it.id }.size == verseActions.size) { "Verse action IDs must be unique" }

    KoinIsolatedContext(
        context = PlatformKoinGraph.koinApplication,
    ) {
        rememberKoinModules { listOf(PlatformReaderKoinModule) }

        val bibleReaderViewModel: BibleReaderViewModel =
            koinViewModel { parametersOf(bibleReference, fontDefinitionProvider) }
        val versionViewModel: BibleVersionsViewModel =
            koinViewModel {
                parametersOf(
                    bibleReaderViewModel.state.value.bibleReference.versionId,
                    { version: BibleVersion ->
                        bibleReaderViewModel.onAction(BibleReaderViewModel.Action.SwitchToVersion(version.id))
                    },
                )
            }
        val context = LocalContext.current
        val lyricsViewModel: ReaderLyricsViewModel =
            koinViewModel {
                parametersOf(
                    BibleAudioTransport.current(context),
                    audioBibleSelection,
                    ReaderPassageHost(
                        passages =
                            bibleReaderViewModel.state.map {
                                ReaderPassage(it.audioReference, it.bibleVersion, it.isNavigationPending)
                            },
                        openChapter = { reference ->
                            bibleReaderViewModel.onAction(BibleReaderViewModel.Action.SelectReference(reference))
                        },
                    ),
                    audioMode,
                )
            }
        SideEffect {
            lyricsViewModel.onAction(ReaderLyricsViewModel.Action.UpdateAudioBibleSelection(audioBibleSelection))
            lyricsViewModel.onAction(ReaderLyricsViewModel.Action.UpdateAudioMode(audioMode))
        }
        val lyricsStateHolder = lyricsViewModel.state.collectAsStateWithLifecycle()
        val hasAudioSession by remember(lyricsStateHolder) {
            derivedStateOf {
                lyricsStateHolder.value.isLyricsOpen || lyricsStateHolder.value.isDrawerActive
            }
        }

        val navController = rememberNavController()
        val onDestinationClick: (BibleReaderDestination) -> Unit = { destination ->
            navController.navigate(destination.route)
        }

        BibleReaderMaterialTheme {
            if (hasAudioSession) {
                ReleaseOnLeave { lyricsViewModel.onAction(ReaderLyricsViewModel.Action.Release) }
            }
            NavHost(
                navController = navController,
                startDestination = BibleReaderDestination.Reader.route,
                modifier = Modifier.background(MaterialTheme.colorScheme.background),
            ) {
                composable(
                    route = BibleReaderDestination.Reader.route,
                ) {
                    BibleScreen(
                        viewModel = bibleReaderViewModel,
                        searchViewModel = viewModel(),
                        signInViewModel = viewModel(),
                        onReferencesClick = {
                            onDestinationClick(BibleReaderDestination.References)
                        },
                        onVersionsClick = {
                            onDestinationClick(BibleReaderDestination.Versions)
                        },
                        onFontsClick = {
                            onDestinationClick(BibleReaderDestination.Fonts)
                        },
                        verseActions = verseActions,
                        bottomBar = bottomBar,
                        lyricsViewModel = lyricsViewModel,
                    )
                }

                composable(
                    route = BibleReaderDestination.Versions.route,
                ) {
                    VersionsScreen(
                        viewModel = versionViewModel,
                        onBackClick = navController::popBackStack,
                        onLanguagesClick = { onDestinationClick(BibleReaderDestination.Languages) },
                        onVersionSelect = { selectedVersion ->
                            navController.popBackStack()
                            bibleReaderViewModel.onAction(
                                BibleReaderViewModel.Action.SwitchToVersion(selectedVersion.id),
                            )
                        },
                    )
                }

                composable(
                    route = BibleReaderDestination.Languages.route,
                ) {
                    LanguagesScreen(
                        viewModel = versionViewModel,
                        onBackClick = navController::popBackStack,
                        onLanguageTagSelected = { languageTag ->
                            versionViewModel.onAction(BibleVersionsViewModel.Action.LanguageSelected(languageTag))
                            navController.popBackStack()
                        },
                    )
                }
                composable(
                    route = BibleReaderDestination.References.route,
                ) {
                    // Collected rather than read off the view model, so the screen appears once the version loads
                    // instead of staying blank for a reader who opened it before the load finished.
                    val readerState by bibleReaderViewModel.state.collectAsStateWithLifecycle()
                    readerState.bibleVersion?.let { version ->
                        val referencesViewModel: ReferencesViewModel =
                            viewModel(factory = ReferencesViewModel.factory(version, readerState.bibleReference))
                        ReferencesScreen(
                            viewModel = referencesViewModel,
                            bibleVersion = version,
                            onSelectionClick = { versionId, bookCode, chapter ->
                                val chapterNumber = chapter.toIntOrNull()
                                if (chapterNumber == null) {
                                    bibleReaderViewModel.onAction(
                                        BibleReaderViewModel.Action.SelectIntro(bookCode, chapter),
                                    )
                                } else {
                                    BibleReference(
                                        versionId = versionId,
                                        bookUSFM = bookCode,
                                        chapter = chapter.toInt(),
                                    ).also {
                                        bibleReaderViewModel.onAction(
                                            BibleReaderViewModel.Action.SelectReference(it),
                                        )
                                    }
                                }
                                navController.popBackStack()
                            },
                            onBackClick = navController::popBackStack,
                        )
                    }
                }
                composable(
                    route = BibleReaderDestination.Fonts.route,
                ) {
                    FontsScreen(
                        viewModel = bibleReaderViewModel,
                        onBackClick = navController::popBackStack,
                    )
                }
            }
        }
    }
}

/**
 * A complete Bible reader offering the default verse actions, [BibleReaderVerseAction.defaults].
 *
 * The sign-in prompt a signed-out reader sees names the host app and shows its reason for asking, both of which come
 * from [YouVersionPlatformConfiguration.appName] and [YouVersionPlatformConfiguration.signInPromptMessage].
 *
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 */
@Composable
public fun BibleReader(
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    bottomBar: @Composable () -> Unit = {},
) {
    BibleReader(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        bottomBar = bottomBar,
        verseActions = BibleReaderVerseAction.defaults,
    )
}

/**
 * A complete Bible reader, taking the sign-in prompt's copy as parameters.
 *
 * @param appName The name of the host app, shown in the sign-in prompt.
 * @param appSignInMessage The host app's own reason for asking the reader to sign in.
 * @param bibleReference The reference to open. When null, the reader restores the last-read reference.
 * @param fontDefinitionProvider The fonts the host app offers in the reader's font settings.
 * @param bottomBar The host app's own bottom bar, drawn below the reader.
 */
@Deprecated("Pass appName and signInPromptMessage to YouVersionPlatformConfiguration.configure() instead.")
@Composable
public fun BibleReader(
    appName: String,
    appSignInMessage: String,
    bibleReference: BibleReference? = null,
    fontDefinitionProvider: FontDefinitionProvider? = null,
    bottomBar: @Composable () -> Unit = {},
) {
    LaunchedEffect(appName, appSignInMessage) {
        YouVersionPlatformConfiguration.configureSignIn(
            appName = appName,
            signInPromptMessage = appSignInMessage,
        )
    }

    BibleReader(
        bibleReference = bibleReference,
        fontDefinitionProvider = fontDefinitionProvider,
        bottomBar = bottomBar,
    )
}

internal sealed class BibleReaderDestination(
    val route: String,
) {
    data object Reader : BibleReaderDestination("reader")

    data object Versions : BibleReaderDestination("versions")

    data object Languages : BibleReaderDestination("languages")

    data object References : BibleReaderDestination("references")

    data object Fonts : BibleReaderDestination("fonts")
}
