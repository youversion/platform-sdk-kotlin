package com.youversion.platform.reader.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.youversion.platform.reader.icons.MoreIcon
import com.youversion.platform.ui.R as UiR

@Composable
internal fun BibleReaderHeaderDropdownMenu(
    isSignInProcessing: Boolean,
    signedIn: Boolean,
    onOpenMenu: () -> Unit,
    onFontSettingsClick: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    showsSearch: Boolean = false,
    onSearchClick: () -> Unit = {},
) {
    var isExpanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = {
            onOpenMenu()
            isExpanded = !isExpanded
        }) {
            Icon(
                imageVector = MoreIcon,
                contentDescription = stringResource(UiR.string.more_menu_aria_label),
            )
        }
        DropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
        ) {
            if (showsSearch) {
                DropdownMenuItem(
                    text = { Text(stringResource(UiR.string.search)) },
                    leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null) },
                    onClick = {
                        isExpanded = false
                        onSearchClick()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(UiR.string.font_and_settings)) },
                onClick = {
                    isExpanded = false
                    onFontSettingsClick()
                },
            )
            if (signedIn) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(UiR.string.sign_out),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        isExpanded = false
                        onSignOutClick()
                    },
                    enabled = !isSignInProcessing,
                )
            } else {
                DropdownMenuItem(
                    text = { Text(stringResource(UiR.string.sign_in)) },
                    onClick = {
                        isExpanded = false
                        onSignInClick()
                    },
                    enabled = !isSignInProcessing,
                )
            }
        }
    }
}
