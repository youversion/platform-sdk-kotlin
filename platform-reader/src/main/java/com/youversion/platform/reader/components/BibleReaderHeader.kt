package com.youversion.platform.reader.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.youversion.platform.ui.theme.BibleReaderMaterialTheme
import com.youversion.platform.ui.theme.ui.BibleReaderTheme
import com.youversion.platform.ui.R as UiR

/**
 * The reader's top toolbar.
 *
 * Its items line up at the end, so Play fades in and out beside Search without moving it. When [showsSearchInToolbar]
 * is `false`, Play cross-fades with Search in Search's place instead.
 *
 * @param showsSearchInOverflow Whether the overflow menu offers Search.
 * @param audioToolbarButton The Play button. Keep passing it while [showsAudioToolbarButton] is `false` so it can fade
 *     out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BibleReaderHeader(
    isSignInProcessing: Boolean,
    signedIn: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    versionAbbreviation: String,
    onVersionClick: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenHeaderMenu: () -> Unit,
    onFontSettingsClick: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    showsSearchInToolbar: Boolean = true,
    showsSearchInOverflow: Boolean = false,
    audioToolbarButton: (@Composable () -> Unit)? = null,
    showsAudioToolbarButton: Boolean = audioToolbarButton != null,
) {
    TopAppBar(
        title = {},
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(end = 16.dp),
            ) {
                if (audioToolbarButton != null) {
                    FadingToolbarItem(
                        isVisible = showsAudioToolbarButton && showsSearchInToolbar,
                        content = audioToolbarButton,
                    )
                }

                Box {
                    FadingToolbarItem(isVisible = showsSearchInToolbar) {
                        IconButton(onClick = onSearchClick) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(UiR.string.search),
                                tint = BibleReaderTheme.colorScheme.textPrimary,
                            )
                        }
                    }
                    if (audioToolbarButton != null) {
                        FadingToolbarItem(
                            isVisible = showsAudioToolbarButton && !showsSearchInToolbar,
                            content = audioToolbarButton,
                        )
                    }
                }

                BibleReaderHeaderDropdownMenu(
                    isSignInProcessing = isSignInProcessing,
                    signedIn = signedIn,
                    onOpenMenu = onOpenHeaderMenu,
                    onFontSettingsClick = onFontSettingsClick,
                    onSignInClick = onSignInClick,
                    onSignOutClick = onSignOutClick,
                    showsSearch = showsSearchInOverflow,
                    onSearchClick = onSearchClick,
                )

                Button(
                    onClick = onVersionClick,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = BibleReaderTheme.colorScheme.buttonSecondary,
                            contentColor = BibleReaderTheme.colorScheme.textPrimary,
                        ),
                    contentPadding =
                        PaddingValues(
                            start = 12.dp,
                            top = 4.dp,
                            end = 12.dp,
                            bottom = 4.dp,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = stringResource(UiR.string.language),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = versionAbbreviation,
                        style = BibleReaderTheme.typography.buttonLabelS,
                    )
                }
            }
        },
        scrollBehavior = scrollBehavior,
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.background,
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun Preview_BibleReaderHeader() {
    BibleReaderMaterialTheme {
        BibleReaderHeader(
            isSignInProcessing = false,
            signedIn = true,
            scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState()),
            versionAbbreviation = "NIV",
            onVersionClick = {},
            onSearchClick = {},
            onOpenHeaderMenu = {},
            onFontSettingsClick = {},
            onSignInClick = {},
            onSignOutClick = {},
        )
    }
}
