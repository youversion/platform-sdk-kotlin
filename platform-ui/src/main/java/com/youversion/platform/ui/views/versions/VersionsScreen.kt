package com.youversion.platform.ui.views.versions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.ui.R
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import com.youversion.platform.ui.views.components.BibleReaderTopAppBar
import com.youversion.platform.ui.views.components.BibleVersionRow
import com.youversion.platform.ui.views.components.LanguageSelector
import com.youversion.platform.ui.views.components.SearchBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@PlatformInternalApi
public fun VersionsScreen(
    viewModel: BibleVersionsViewModel,
    onBackClick: () -> Unit,
    onLanguagesClick: () -> Unit,
    onVersionSelect: (BibleVersion) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }

    val handleBack = {
        isSearchVisible = false
        viewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged(""))
        onBackClick()
    }

    BackHandler(enabled = isSearchVisible) {
        isSearchVisible = false
        viewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged(""))
    }

    Scaffold(
        topBar = {
            BibleReaderTopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.bible_versions_heading),
                            style = BibleReaderTheme.typography.headerM,
                        )
                        if (state.versionsCount > 0) {
                            Text(
                                text =
                                    stringResource(
                                        R.string.versions_statistics,
                                        state.versionsCount,
                                        state.languagesCount,
                                    ),
                                style = BibleReaderTheme.typography.captionXS,
                            )
                        }
                    }
                },
                onBackClick = handleBack,
                actions = {
                    IconButton(
                        onClick = {
                            isSearchVisible = !isSearchVisible
                            if (!isSearchVisible) {
                                viewModel.onAction(
                                    BibleVersionsViewModel.Action.VersionSearchQueryChanged(""),
                                )
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (!isSearchVisible) Icons.Default.Search else Icons.Default.Close,
                            contentDescription =
                                stringResource(
                                    if (!isSearchVisible) R.string.search_bible_versions else R.string.close_search_bar,
                                ),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            if (isSearchVisible) {
                SearchBar(
                    query = state.versionSearchQuery,
                    onQueryChange = { viewModel.onAction(BibleVersionsViewModel.Action.VersionSearchQueryChanged(it)) },
                    modifier =
                        Modifier.padding(
                            horizontal = 20.dp,
                        ),
                )
            }
            Box {
                LazyColumn(
                    contentPadding =
                        PaddingValues(
                            top = if (isSearchVisible) 0.dp else 16.dp,
                            bottom = 32.dp,
                        ),
                ) {
                    if (state.showLanguageSelector) {
                        item {
                            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                                LanguageSelector(
                                    activeLanguageName = state.activeLanguageName,
                                    enabled = !state.initializing,
                                    onClick = onLanguagesClick,
                                )
                            }
                        }
                    }

                    item {
                        BibleVersionsSectionHeader(
                            title =
                                stringResource(
                                    R.string.active_language_versions_header,
                                    state.activeLanguageName,
                                    state.activeLanguageVersionsCount,
                                ),
                        )
                    }

                    when {
                        state.initializing -> {
                            item {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth(),
                                ) {
                                    CircularProgressIndicator()
                                }
                            }
                        }

                        state.hasLoadFailed -> {
                            item {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.versions_load_error),
                                    )
                                }
                            }
                        }

                        state.showEmptyState -> {
                            item {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.no_versions_found))
                                }
                            }
                        }

                        else -> {
                            items(
                                items = state.filteredVersions,
                                key = { it.id },
                            ) { version ->
                                BibleVersionRow(
                                    bibleVersion = version,
                                    onVersionInfoClick = {
                                        viewModel.onAction(
                                            BibleVersionsViewModel.Action.VersionInfoTapped(version),
                                        )
                                    },
                                    onVersionClick = {
                                        viewModel.onAction(BibleVersionsViewModel.Action.VersionSelected(version))
                                        onVersionSelect(version)
                                    },
                                )
                            }
                        }
                    }
                }

                state.selectedBibleVersion?.let {
                    VersionInfoBottomSheet(
                        bibleVersion = it,
                        organization = state.selectedOrganization,
                        onDismissRequest = { viewModel.onAction(BibleVersionsViewModel.Action.VersionDismissed) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BibleVersionsSectionHeader(title: String) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(
            text = title,
            style = BibleReaderTheme.typography.headerM,
        )
    }
}

@Composable
@Preview
private fun Preview_VersionsList() {
    BibleReaderMaterialTheme {
        Surface {
            LazyColumn {
                items(items = listOf(BibleVersion.preview, BibleVersion.preview, BibleVersion.preview)) {
                    BibleVersionRow(
                        bibleVersion = it,
                        onVersionInfoClick = {},
                        onVersionClick = {},
                    )
                }
            }
        }
    }
}
