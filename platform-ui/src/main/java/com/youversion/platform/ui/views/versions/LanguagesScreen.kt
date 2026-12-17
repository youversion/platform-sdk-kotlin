package com.youversion.platform.ui.views.versions

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.ui.R
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import com.youversion.platform.ui.views.components.BibleLanguageRow
import com.youversion.platform.ui.views.components.BibleReaderTopAppBar
import com.youversion.platform.ui.views.components.LanguageRowItem
import com.youversion.platform.ui.views.components.SearchBar
import kotlinx.coroutines.launch

private enum class LanguageTab(
    @StringRes val labelRes: Int,
) {
    SUGGESTED(R.string.suggested),
    ALL(R.string.all),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@PlatformInternalApi
public fun LanguagesScreen(
    viewModel: BibleVersionsViewModel,
    onBackClick: () -> Unit,
    onLanguageTagSelected: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.onAction(BibleVersionsViewModel.Action.LanguagesOpened)
    }

    val pagerState =
        rememberPagerState(initialPage = LanguageTab.SUGGESTED.ordinal) { 2 }
    val scope = rememberCoroutineScope()

    val handleBack = {
        isSearchVisible = false
        viewModel.onAction(BibleVersionsViewModel.Action.LanguageSearchQueryChanged(""))
        onBackClick()
    }

    BackHandler(enabled = isSearchVisible) {
        isSearchVisible = false
        viewModel.onAction(BibleVersionsViewModel.Action.LanguageSearchQueryChanged(""))
    }

    Scaffold(
        topBar = {
            BibleReaderTopAppBar(
                title = stringResource(R.string.select_language),
                onBackClick = handleBack,
                actions = {
                    IconButton(
                        onClick = {
                            isSearchVisible = !isSearchVisible
                            if (!isSearchVisible) {
                                viewModel.onAction(
                                    BibleVersionsViewModel.Action.LanguageSearchQueryChanged(""),
                                )
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (!isSearchVisible) Icons.Default.Search else Icons.Default.Close,
                            contentDescription =
                                stringResource(
                                    if (!isSearchVisible) {
                                        R.string.search_languages
                                    } else {
                                        R.string.close_search_bar
                                    },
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
                    query = state.languageSearchQuery,
                    onQueryChange = {
                        viewModel.onAction(
                            BibleVersionsViewModel.Action.LanguageSearchQueryChanged(it),
                        )
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                LanguagesTab(
                    languages = state.filteredAllLanguages,
                    showProgress = state.languagesInitializing,
                    onLanguageClick = onLanguageTagSelected,
                )
            } else {
                PrimaryTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = BibleReaderTheme.colorScheme.canvasPrimary,
                    contentColor = BibleReaderTheme.colorScheme.textPrimary,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(pagerState.targetPage, matchContentSize = true),
                            color = BibleReaderTheme.colorScheme.textPrimary,
                            width = Dp.Unspecified,
                        )
                    },
                ) {
                    LanguageTab.entries.forEachIndexed { index, destination ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            text = {
                                Text(
                                    text =
                                        if (destination == LanguageTab.ALL && state.allLanguagesCount > 0) {
                                            stringResource(R.string.all_languages_tab, state.allLanguagesCount)
                                        } else {
                                            stringResource(destination.labelRes)
                                        },
                                )
                            },
                        )
                    }
                }
                HorizontalPager(
                    state = pagerState,
                ) { page ->
                    when (page) {
                        0 -> {
                            LanguagesTab(
                                languages = state.suggestedLanguages,
                                showProgress = state.languagesInitializing,
                                onLanguageClick = onLanguageTagSelected,
                            )
                        }

                        1 -> {
                            LanguagesTab(
                                languages = state.allLanguages,
                                showProgress = state.languagesInitializing,
                                onLanguageClick = onLanguageTagSelected,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguagesTab(
    languages: List<LanguageRowItem>,
    showProgress: Boolean,
    onLanguageClick: (String) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(vertical = 20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (showProgress) {
            item {
                CircularProgressIndicator()
            }
        }
        items(
            items = languages,
            key = { it.languageTag },
        ) { language ->
            BibleLanguageRow(
                language = language,
                onClick = { onLanguageClick(language.languageTag) },
            )
        }
    }
}
