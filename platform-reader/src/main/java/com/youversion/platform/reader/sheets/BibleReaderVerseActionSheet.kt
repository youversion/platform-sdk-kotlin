package com.youversion.platform.reader.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import com.youversion.platform.core.highlights.models.highlightRgbOrNull
import com.youversion.platform.reader.BibleReaderVerseAction
import com.youversion.platform.reader.icons.BookmarkIcon
import com.youversion.platform.reader.icons.CopyIcon
import com.youversion.platform.ui.theme.ReaderColorScheme
import com.youversion.platform.ui.theme.readerColorScheme
import java.text.NumberFormat
import java.util.Locale
import com.youversion.platform.ui.R as UiR

/**
 * The actions offered for the current verse selection, in the order of [actions].
 *
 * Copy and share need no account. Highlighting does, so [showsHighlightColors] hides the color picker entirely when
 * the reader has no account and no way to get one — a control that could never work is not shown. When the reader is
 * signed out but sign-in is available, the colors are shown and tapping one asks them to sign in.
 *
 * Save carries a badge with [savedNoteCount], the number of saved notes touching the selection, and screen readers
 * hear it after the button's label. At zero there is no badge.
 */
@Composable
internal fun BibleReaderVerseActionSheet(
    actions: List<BibleReaderVerseAction>,
    highlightSwatches: List<HighlightSwatch>,
    showsHighlightColors: Boolean,
    savedNoteCount: Int,
    onAddHighlight: (String) -> Unit,
    onRemoveHighlight: (String) -> Unit,
    onSave: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onCustomAction: (BibleReaderVerseAction) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                when (action.kind) {
                    BibleReaderVerseAction.Kind.HIGHLIGHT -> {
                        if (showsHighlightColors && highlightSwatches.isNotEmpty()) {
                            HighlightColorPicker(
                                highlightSwatches = highlightSwatches,
                                onAddHighlight = onAddHighlight,
                                onRemoveHighlight = onRemoveHighlight,
                            )
                        }
                    }

                    BibleReaderVerseAction.Kind.SAVE -> {
                        VerseActionButton(
                            icon = BookmarkIcon,
                            label = stringResource(UiR.string.notes_save),
                            onClick = onSave,
                            savedNoteCount = savedNoteCount,
                        )
                    }

                    BibleReaderVerseAction.Kind.COPY -> {
                        VerseActionButton(
                            icon = CopyIcon,
                            label = stringResource(UiR.string.copy),
                            onClick = onCopy,
                        )
                    }

                    BibleReaderVerseAction.Kind.SHARE -> {
                        VerseActionButton(
                            icon = Icons.Outlined.Share,
                            label = stringResource(UiR.string.share),
                            onClick = onShare,
                        )
                    }

                    BibleReaderVerseAction.Kind.CUSTOM -> {
                        VerseActionButton(
                            icon = requireNotNull(action.icon),
                            label = requireNotNull(action.label),
                            onClick = { onCustomAction(action) },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun HighlightColorPicker(
    highlightSwatches: List<HighlightSwatch>,
    onAddHighlight: (String) -> Unit,
    onRemoveHighlight: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .height(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                .padding(horizontal = 12.dp),
    ) {
        highlightSwatches.forEach { swatch ->
            HighlightColorButton(
                swatch = swatch,
                onClick = {
                    if (swatch.isSelected) onRemoveHighlight(swatch.hexColor) else onAddHighlight(swatch.hexColor)
                },
            )
        }
    }
}

/**
 * A single swatch in the highlight color picker.
 *
 * The swatch is mixed into the reader background so it shows the color the highlight will actually
 * be on the page; the palette color on its own would read differently against the sheet behind it.
 *
 * [contentDescription] replaces the spoken "Add/Remove … highlight" label for pickers that choose a color rather
 * than highlight verses, such as the notes composer. The swatch announces whether it is selected either way. A color
 * outside the palette has no name, so it is spoken as its hex value.
 */
@Composable
internal fun HighlightColorButton(
    swatch: HighlightSwatch,
    onClick: () -> Unit,
    contentDescription: String? = null,
) {
    val isSelected = swatch.isSelected
    val colorName =
        swatch.highlightColor?.let { stringResource(it.nameResId) }
            ?: "#" + swatch.hexColor.removePrefix("#").uppercase()
    val spokenDescription =
        contentDescription ?: stringResource(
            if (isSelected) {
                UiR.string.remove_highlight_aria_label
            } else {
                UiR.string.add_highlight_aria_label
            },
            colorName,
        )
    val readerColorScheme = MaterialTheme.readerColorScheme
    val swatchColor =
        swatch.highlightColor?.swatchColor(readerColorScheme)
            ?: readerColorScheme.mixedHighlightColor(Color(0xFF000000L or (highlightRgbOrNull(swatch.hexColor) ?: 0L)))
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(swatchColor)
                .border(
                    width = 1.dp,
                    color = readerColorScheme.foreground.copy(alpha = 0.2f),
                    shape = CircleShape,
                ).clickable(
                    interactionSource = null,
                    indication = ripple(),
                    onClick = onClick,
                ).semantics {
                    this.contentDescription = spokenDescription
                    selected = isSelected
                },
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = readerColorScheme.foreground,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun VerseActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    savedNoteCount: Int = 0,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier =
            Modifier
                .sizeIn(minWidth = 56.dp, minHeight = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                .clickable(
                    interactionSource = null,
                    indication = ripple(),
                    onClick = onClick,
                ).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Layout(
            content = {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                if (savedNoteCount > 0) {
                    SavedNoteCountBadge(savedNoteCount = savedNoteCount)
                }
            },
        ) { measurables, constraints ->
            val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val iconPlaceable = measurables.first().measure(looseConstraints)
            val badgePlaceable = measurables.getOrNull(1)?.measure(looseConstraints)
            val width = maxOf(iconPlaceable.width, 2 * (badgePlaceable?.width ?: 0))
            layout(width, iconPlaceable.height) {
                iconPlaceable.placeRelative((width - iconPlaceable.width) / 2, 0)
                badgePlaceable?.placeRelative(width / 2, (-6).dp.roundToPx())
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A pill with [savedNoteCount] formatted for the locale, in the sheet's inverted colors, announced as "Previously Saved"
 * and the count.
 */
@Composable
private fun SavedNoteCountBadge(savedNoteCount: Int) {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val countText = remember(locale, savedNoteCount) { NumberFormat.getIntegerInstance(locale).format(savedNoteCount) }
    val spokenCount = stringResource(UiR.string.notes_previously_saved) + " " + countText
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                .background(MaterialTheme.colorScheme.onSurface, CircleShape)
                .padding(horizontal = 4.dp)
                .semantics { contentDescription = spokenCount },
    ) {
        Text(
            text = countText,
            fontSize = 10.sp,
            lineHeight = 10.sp,
            color = MaterialTheme.colorScheme.surface,
        )
    }
}

/**
 * Resolves the palette color of this highlight into the color its picker swatch is filled with,
 * mixing it into the reader background the same way the verse fill is so the swatch shows the color
 * the highlight will actually be on the page.
 */
internal fun HighlightColor.swatchColor(readerColorScheme: ReaderColorScheme): Color =
    readerColorScheme.mixedHighlightColor(color)
