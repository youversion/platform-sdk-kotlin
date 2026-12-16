package com.youversion.platform.ui.views.versions

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.ui.di.PlatformUIKoinModule
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import com.youversion.platform.ui.utilities.ObserveAsEvents
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.module.rememberKoinModules
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.parameter.parametersOf
import java.util.UUID

private val LabelVerticalPadding = 4.dp

/**
 * The pill that shows the current version and opens the version picker.
 *
 * @param onPillHeightChange Called with the pill's drawn height, which can be less than its 48dp touch target.
 */
@OptIn(ExperimentalMaterial3Api::class, KoinExperimentalAPI::class)
@Composable
internal fun BibleVersionPickingButton(
    initialVersionId: Int,
    modifier: Modifier = Modifier,
    onVersionChange: ((BibleVersion) -> Unit)? = null,
    onPillHeightChange: ((Dp) -> Unit)? = null,
) {
    KoinIsolatedContext(context = PlatformKoinGraph.koinApplication) {
        rememberKoinModules { listOf(PlatformUIKoinModule) }

        var isShowingSheet by remember { mutableStateOf(false) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val latestOnVersionChange = rememberUpdatedState(onVersionChange)
        val latestOnPillHeightChange = rememberUpdatedState(onPillHeightChange)
        val density = LocalDensity.current
        val viewModelKey = rememberSaveable { UUID.randomUUID().toString() }

        val viewModel: BibleVersionsViewModel =
            koinViewModel(key = viewModelKey) {
                parametersOf(initialVersionId)
            }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val currentVersion = state.currentVersion

        LaunchedEffect(initialVersionId) {
            viewModel.onAction(SyncInitialVersion(initialVersionId))
        }

        ObserveAsEvents(viewModel.events) { event ->
            if (event is VersionChosen) latestOnVersionChange.value?.invoke(event.version)
        }

        BibleReaderMaterialTheme {
            Button(
                onClick = { isShowingSheet = true },
                modifier = modifier,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = BibleReaderTheme.colorScheme.buttonSecondary,
                        contentColor = BibleReaderTheme.colorScheme.textPrimary,
                    ),
                contentPadding =
                    PaddingValues(
                        start = 12.dp,
                        top = LabelVerticalPadding,
                        end = 12.dp,
                        bottom = LabelVerticalPadding,
                    ),
            ) {
                Text(
                    text = currentVersion?.localizedAbbreviation ?: currentVersion?.abbreviation ?: " ",
                    style = BibleReaderTheme.typography.buttonLabelS,
                    modifier =
                        Modifier.onSizeChanged { labelSize ->
                            val labelHeight = with(density) { labelSize.height.toDp() }
                            latestOnPillHeightChange.value?.invoke(
                                maxOf(ButtonDefaults.MinHeight, labelHeight + LabelVerticalPadding * 2),
                            )
                        },
                )
            }

            if (isShowingSheet) {
                ModalBottomSheet(onDismissRequest = { isShowingSheet = false }, sheetState = sheetState) {
                    BibleVersionsStack(
                        viewModel = viewModel,
                        onDismiss = { isShowingSheet = false },
                        onVersionSelect = { selectedVersion ->
                            viewModel.onAction(BibleVersionsViewModel.Action.VersionSelected(selectedVersion))
                            isShowingSheet = false
                        },
                    )
                }
            }
        }
    }
}
