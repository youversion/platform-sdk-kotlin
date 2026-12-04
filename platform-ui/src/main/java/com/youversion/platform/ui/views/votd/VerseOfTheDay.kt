package com.youversion.platform.ui.views.votd

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youversion.platform.core.BibleDefaults
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.ui.R
import com.youversion.platform.ui.di.PlatformUIKoinModule
import com.youversion.platform.ui.icons.ShareIcon
import com.youversion.platform.ui.icons.VotdIcon
import com.youversion.platform.ui.icons.YvBibleAppDarkIcon
import com.youversion.platform.ui.icons.YvBibleAppLightIcon
import com.youversion.platform.ui.views.BibleText
import com.youversion.platform.ui.views.BibleTextOptions
import com.youversion.platform.ui.views.PreviewBackground
import com.youversion.platform.ui.views.ProvideVersionDirection
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.module.rememberKoinModules
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.parameter.parametersOf

@Composable
public fun CompactVerseOfTheDay(
    bibleVersionId: Int = BibleDefaults.VERSION_ID,
    showIcon: Boolean = true,
    dark: Boolean = isSystemInDarkTheme(),
) {
    InternalVerseOfTheDay(
        bibleVersionId = bibleVersionId,
        showIcon = showIcon,
        dark = dark,
        compact = true,
    )
}

@Composable
public fun VerseOfTheDay(
    bibleVersionId: Int = BibleDefaults.VERSION_ID,
    showIcon: Boolean = true,
    dark: Boolean = isSystemInDarkTheme(),
    onShareClick: () -> Unit = {},
    onFullChapterClick: () -> Unit = {},
) {
    InternalVerseOfTheDay(
        bibleVersionId = bibleVersionId,
        showIcon = showIcon,
        dark = dark,
        compact = false,
        onShareClick = onShareClick,
        onFullChapterClick = onFullChapterClick,
    )
}

@OptIn(KoinExperimentalAPI::class)
@Composable
private fun InternalVerseOfTheDay(
    bibleVersionId: Int,
    showIcon: Boolean = true,
    dark: Boolean = isSystemInDarkTheme(),
    compact: Boolean = false,
    onShareClick: () -> Unit = {},
    onFullChapterClick: () -> Unit = {},
) {
    KoinIsolatedContext(
        context = PlatformKoinGraph.koinApplication,
    ) {
        rememberKoinModules { listOf(PlatformUIKoinModule) }
        val viewModel: VerseOfTheDayViewModel = koinViewModel { parametersOf(bibleVersionId) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        Box {
            if (state.isLoading) {
                CircularProgressIndicator()
            } else {
                if (state.bibleReference != null && state.bibleVersion != null) {
                    if (compact) {
                        CompactVerseOfTheDayContent(
                            bibleReference = state.bibleReference!!,
                            bibleVersion = state.bibleVersion!!,
                            dark = dark,
                            showIcon = showIcon,
                        )
                    } else {
                        VerseOfTheDayContent(
                            bibleReference = state.bibleReference!!,
                            bibleVersion = state.bibleVersion!!,
                            dark = dark,
                            showIcon = showIcon,
                            onShareClick = onShareClick,
                            onFullChapterClick = onFullChapterClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VerseOfTheDayContent(
    bibleReference: BibleReference,
    bibleVersion: BibleVersion,
    dark: Boolean,
    showIcon: Boolean,
    onShareClick: () -> Unit = {},
    onFullChapterClick: () -> Unit = {},
) {
    val foregroundColor = if (dark) Color(0xFFBFBDBD) else Color(0xFF636161)
    val buttonColor = if (dark) Color(0xFF353333) else Color(0xFFEDEBEB)

    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (showIcon) {
                Icon(
                    imageVector = VotdIcon,
                    modifier = Modifier.size(44.dp),
                    contentDescription = stringResource(R.string.verse_of_the_day),
                )
            }
            Text(
                text = stringResource(R.string.verse_of_the_day).uppercase(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = foregroundColor,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onShareClick) {
                Icon(
                    imageVector = ShareIcon,
                    modifier = Modifier.size(24.dp),
                    contentDescription = stringResource(R.string.share),
                )
            }
        }
        Box {
            BibleText(
                reference = bibleReference,
                textOptions =
                    BibleTextOptions(
                        fontSize = 16.sp,
                    ),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = bibleVersion.displayTitle(bibleReference, includesVersionAbbreviation = true),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        VersionCopyright(
            bibleVersion = bibleVersion,
            color = foregroundColor,
            modifier = Modifier.padding(bottom = 16.dp),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = onFullChapterClick,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = buttonColor,
                        contentColor = foregroundColor,
                    ),
            ) {
                Text(
                    text = stringResource(R.string.full_chapter),
                )
            }
            Image(
                imageVector =
                    if (dark) YvBibleAppDarkIcon else YvBibleAppLightIcon,
                contentDescription = "YouVersion Logo",
            )
        }
    }
}

@Composable
private fun CompactVerseOfTheDayContent(
    bibleReference: BibleReference,
    bibleVersion: BibleVersion,
    dark: Boolean,
    showIcon: Boolean,
) {
    val foregroundColor = if (dark) Color(0xFFBFBDBD) else Color(0xFF636161)

    Column {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (showIcon) {
                Icon(
                    imageVector = VotdIcon,
                    modifier = Modifier.size(44.dp),
                    contentDescription = stringResource(R.string.verse_of_the_day),
                )
            }
            Column {
                Text(
                    text = stringResource(R.string.verse_of_the_day).uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = foregroundColor,
                )

                Text(
                    text = bibleVersion.displayTitle(bibleReference, includesVersionAbbreviation = true),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
        }
        BibleText(
            reference = bibleReference,
            textOptions =
                BibleTextOptions(
                    fontSize = 16.sp,
                ),
        )
        VersionCopyright(
            bibleVersion = bibleVersion,
            color = foregroundColor,
        )
    }
}

@Composable
private fun VersionCopyright(
    bibleVersion: BibleVersion,
    color: Color,
    modifier: Modifier = Modifier,
) {
    bibleVersion.attribution()?.let { copyright ->
        ProvideVersionDirection(isRightToLeft = bibleVersion.isRightToLeft) {
            Text(
                text = copyright,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = color,
                modifier = modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview
@Composable
private fun Preview_VerseOfTheDay() {
    PreviewBackground(dark = true) {
        InternalVerseOfTheDay(
            bibleVersionId = 1,
        )
    }
}
