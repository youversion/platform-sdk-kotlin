package com.youversion.platform.ui.views

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.StringAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.highlights.models.BibleHighlight
import com.youversion.platform.core.highlights.models.highlightRgbOrNull
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.ui.R
import com.youversion.platform.ui.icons.FootnotesIcon
import com.youversion.platform.ui.icons.LockIcon
import com.youversion.platform.ui.icons.WifiExclamationIcon
import com.youversion.platform.ui.theme.ReaderColorScheme
import com.youversion.platform.ui.theme.UntitledSerif
import com.youversion.platform.ui.theme.readerColorScheme
import com.youversion.platform.ui.views.rendering.BibleReferenceAttribute
import com.youversion.platform.ui.views.rendering.BibleTextBlock
import com.youversion.platform.ui.views.rendering.BibleTextCategory
import com.youversion.platform.ui.views.rendering.BibleTextCategoryAttribute

private const val FOOTNOTE_IMAGE_ID = "footnote_image_id"
private const val FOOTNOTE_IMAGE_ON_DARK_HIGHLIGHT_ID = "footnote_image_on_dark_highlight_id"

/** The gray of the Swift SDK's default verse selection underline. */
private val DefaultSelectionColor = Color(0xFF8E8E93)

private val DefaultFootnoteMarker: AnnotatedString =
    buildAnnotatedString {
        pushStyle(SpanStyle(baselineShift = BaselineShift.Superscript))
        append("\u00A0※ ")
        pop()
    }

internal val ImageFootnoteMarker: AnnotatedString =
    buildAnnotatedString { appendInlineContent(id = FOOTNOTE_IMAGE_ID) }

public class BibleTextOptions(
    public val fontFamily: FontFamily = UntitledSerif,
    public val fontSize: TextUnit = 16.sp,
    /**
     * Extra space between lines as a fraction of [fontSize]; null means
     * [DEFAULT_LINE_SPACING_FRACTION].
     */
    public val lineSpacingFraction: Float? = null,
    public val paragraphSpacing: TextUnit? = null,
    /**
     * The scripture's color; null means the enclosing [LocalTextStyle] color, or [LocalContentColor] when that is
     * unspecified, as a [Text] with no color of its own would draw.
     */
    public val textColor: Color? = null,
    /**
     * The Words of Christ color; [Color.Unspecified] means the reader theme supplies it.
     *
     * Unset is spelled with the sentinel rather than null, unlike the nullable colors around it,
     * to keep the property binary compatible for consumers compiled against an earlier release.
     */
    public val wocColor: Color = Color.Unspecified,
    public val renderHeadlines: Boolean = true,
    public val renderVerseNumbers: Boolean = true,
    public val footnoteMode: BibleTextFootnoteMode = BibleTextFootnoteMode.NONE,
    public val footnoteMarker: AnnotatedString? = DefaultFootnoteMarker,
    public val selectionColor: Color? = null,
) {
    internal val inlineContentMap =
        mapOf(
            FOOTNOTE_IMAGE_ID to footnoteImageContent(isOnDarkHighlight = false),
            FOOTNOTE_IMAGE_ON_DARK_HIGHLIGHT_ID to footnoteImageContent(isOnDarkHighlight = true),
        )

    private fun footnoteImageContent(isOnDarkHighlight: Boolean) =
        InlineTextContent(
            Placeholder(
                width = fontSize * 1.5,
                height = fontSize,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
            ),
        ) {
            val iconSize = with(LocalDensity.current) { fontSize.toDp() }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .offset(y = -iconSize / 4)
                        .alpha(if (isOnDarkHighlight) 1f else 0.8f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = FootnotesIcon,
                    contentDescription = stringResource(R.string.footnote_aria_label),
                    modifier = Modifier.size(iconSize),
                    tint = if (isOnDarkHighlight) Color.White else LocalContentColor.current.copy(alpha = 0.6f),
                )
            }
        }

    /** Line height including [lineSpacingFraction], or the default when it is unset. */
    internal val resolvedLineHeight: TextUnit
        get() = fontSize * (BASE_LINE_HEIGHT + (lineSpacingFraction ?: DEFAULT_LINE_SPACING_FRACTION))

    /** Extra leading in the same units as [fontSize], used to pad a block's bottom margin. */
    internal val extraLeading: Float
        get() = fontSize.value * (lineSpacingFraction ?: DEFAULT_LINE_SPACING_FRACTION)

    /** [wocColor] when it is set, otherwise the Words of Christ color [readerColorScheme] supplies. */
    internal fun resolvedWordsOfChristColor(readerColorScheme: ReaderColorScheme): Color =
        wocColor.takeIf { it.isSpecified } ?: readerColorScheme.wordsOfChristColor

    /** [textColor] when it is set, otherwise the color a [Text] with no color of its own draws in. */
    @Composable
    internal fun resolvedTextColor(): Color =
        textColor ?: LocalTextStyle.current.color.takeOrElse { LocalContentColor.current }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleTextOptions) return false
        return fontFamily == other.fontFamily &&
            fontSize == other.fontSize &&
            lineSpacingFraction?.toBits() == other.lineSpacingFraction?.toBits() &&
            paragraphSpacing == other.paragraphSpacing &&
            textColor == other.textColor &&
            wocColor == other.wocColor &&
            renderHeadlines == other.renderHeadlines &&
            renderVerseNumbers == other.renderVerseNumbers &&
            footnoteMode == other.footnoteMode &&
            footnoteMarker == other.footnoteMarker &&
            selectionColor == other.selectionColor
    }

    override fun hashCode(): Int {
        var result = fontFamily.hashCode()
        result = 31 * result + fontSize.hashCode()
        result = 31 * result + lineSpacingFraction.hashCode()
        result = 31 * result + paragraphSpacing.hashCode()
        result = 31 * result + textColor.hashCode()
        result = 31 * result + wocColor.hashCode()
        result = 31 * result + renderHeadlines.hashCode()
        result = 31 * result + renderVerseNumbers.hashCode()
        result = 31 * result + footnoteMode.hashCode()
        result = 31 * result + footnoteMarker.hashCode()
        result = 31 * result + selectionColor.hashCode()
        return result
    }

    override fun toString(): String =
        "BibleTextOptions(fontFamily=$fontFamily, fontSize=$fontSize, lineSpacingFraction=$lineSpacingFraction, " +
            "paragraphSpacing=$paragraphSpacing, textColor=$textColor, wocColor=$wocColor, " +
            "renderHeadlines=$renderHeadlines, renderVerseNumbers=$renderVerseNumbers, " +
            "footnoteMode=$footnoteMode, footnoteMarker=$footnoteMarker, selectionColor=$selectionColor)"

    public companion object {
        /** Extra leading applied when [lineSpacingFraction] is unset. */
        public const val DEFAULT_LINE_SPACING_FRACTION: Float = 0.4f

        // The line height a font already carries before any extra leading is added.
        private const val BASE_LINE_HEIGHT = 1.2f
    }
}

@PlatformInternalApi
public fun Int.convertToEnumeration(): String {
    val value = 'a'.code + minOf(25, this)
    return value.toChar().toString()
}

public enum class BibleTextFootnoteMode {
    NONE,
    INLINE,
    MARKER,
    LETTERS,
    IMAGE,
}

public enum class BibleTextLoadingPhase {
    INACTIVE,
    LOADING,
    FAILED,
    NOT_PERMITTED,
    SUCCESS,
}

/**
 * Renders the chapter, or the passage within it, named by [reference].
 *
 * Changing [textOptions] once the chapter has loaded restyles it in place: the current text stays on screen and
 * the phase stays [BibleTextLoadingPhase.SUCCESS], without passing through [BibleTextLoadingPhase.LOADING], until
 * the restyled text arrives. A restyle that fails keeps the chapter as it was styled and stays
 * [BibleTextLoadingPhase.SUCCESS].
 *
 * The scripture lays out in its version's direction, overriding the host's [LocalLayoutDirection] inside it, so a
 * right-to-left version reads right to left on a left-to-right device and the reverse.
 *
 * @param reference The passage to render.
 * @param textOptions Text styling options (font family, font size, line spacing, etc.).
 * @param selectedVerses The verses to draw as selected.
 * @param onVerseSelectedChange Callback invoked when a tap adds a verse to or removes it from the selection.
 * @param onVerseTap Callback invoked when a verse is tapped, with the tap position.
 * @param onFootnoteTap Callback invoked when a footnote icon is tapped, providing the footnotes for that verse.
 * @param placeholder A composable to display during loading and error states.
 * @param onStateChange Callback invoked when the loading phase changes.
 * @param onBlocksChange Callback invoked with the rendered blocks each time a load succeeds, so a host that needs
 * the same content can reuse them instead of rendering the chapter twice. It fires once per successful load: on
 * first composition, and again whenever [reference] or [textOptions] compares unequal to the previous value or the
 * resolved text or Words of Christ color changes, such as when [BibleTextOptions.textColor] is null and the theme
 * changes. It
 * does not fire when a load fails, is not permitted, or is cancelled. The blocks are rebuilt from scratch on every
 * load and carry no stable identity, so replace the previous list wholesale rather than diffing against it.
 */
@Composable
public fun BibleText(
    reference: BibleReference,
    textOptions: BibleTextOptions = BibleTextOptions(),
    selectedVerses: Set<BibleReference> = emptySet(),
    onVerseSelectedChange: (Set<BibleReference>) -> Unit = {},
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)? = null,
    onFootnoteTap: ((reference: BibleReference, footNotes: List<AnnotatedString>) -> Unit)? = null,
    placeholder: @Composable (BibleTextLoadingPhase) -> Unit = { StandardPlaceholder(it) },
    onStateChange: (BibleTextLoadingPhase) -> Unit = {},
    onBlocksChange: (List<BibleTextBlock>) -> Unit = {},
) {
    BibleTextContent(
        reference = reference,
        textOptions = textOptions,
        selectedVerses = selectedVerses,
        onVerseSelectedChange = onVerseSelectedChange,
        onVerseTap = onVerseTap,
        onFootnoteTap = onFootnoteTap,
        placeholder = placeholder,
        onStateChange = onStateChange,
        onBlocksChange = onBlocksChange,
        verseIndicatorStyle = null,
        onVerseIndicatorTap = null,
    )
}

/**
 * Renders the chapter, or the passage within it, named by [reference], marking the verse numbers
 * [verseIndicatorStyle] gives a style to. Every other parameter behaves as in the [BibleText] overload without it.
 *
 * [verseIndicatorStyle] has no default, so a call without it, including one whose trailing lambda is
 * [onBlocksChange], keeps resolving to that overload.
 *
 * @param verseIndicatorStyle Returns the style to mark a verse's number with, or null to leave it as it is. A verse
 * number only shows an indicator when [BibleTextOptions.renderVerseNumbers] renders it. Indicators are drawn over
 * highlights. It runs during composition, so a Compose state it reads updates the markers when that state changes.
 * Keep it quick and free of side effects; load what it reads outside this composable.
 * @param onVerseIndicatorTap Callback invoked with the verse when its indicator is tapped. An indicator tap does not
 * reach [onVerseTap], and wins where the indicator's tap target overlaps the text around it.
 */
@Composable
public fun BibleText(
    reference: BibleReference,
    textOptions: BibleTextOptions = BibleTextOptions(),
    selectedVerses: Set<BibleReference> = emptySet(),
    onVerseSelectedChange: (Set<BibleReference>) -> Unit = {},
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)? = null,
    onFootnoteTap: ((reference: BibleReference, footNotes: List<AnnotatedString>) -> Unit)? = null,
    placeholder: @Composable (BibleTextLoadingPhase) -> Unit = { StandardPlaceholder(it) },
    onStateChange: (BibleTextLoadingPhase) -> Unit = {},
    onBlocksChange: (List<BibleTextBlock>) -> Unit = {},
    verseIndicatorStyle: (BibleReference) -> BibleVerseIndicatorStyle?,
    onVerseIndicatorTap: ((BibleReference) -> Unit)? = null,
) {
    BibleTextContent(
        reference = reference,
        textOptions = textOptions,
        selectedVerses = selectedVerses,
        onVerseSelectedChange = onVerseSelectedChange,
        onVerseTap = onVerseTap,
        onFootnoteTap = onFootnoteTap,
        placeholder = placeholder,
        onStateChange = onStateChange,
        onBlocksChange = onBlocksChange,
        verseIndicatorStyle = verseIndicatorStyle,
        onVerseIndicatorTap = onVerseIndicatorTap,
    )
}

/**
 * Renders the chapter, or the passage within it, named by [reference], and marks the number of every verse the
 * signed-in user has a note on in [reference]'s Bible version. Every other parameter behaves as in the [BibleText]
 * overload without it.
 *
 * Notes load only while a user is signed in and has granted
 * [READ_NOTES][com.youversion.platform.core.users.model.YouVersionPermissions.READ_NOTES], so request it when signing
 * in. Every page of the chapter's notes is loaded and the markers appear once they all have. A refresh keeps the markers
 * shown until it succeeds; a failed one leaves them as they were. Signing out, another account signing in, or the
 * server refusing access removes them. A note created, changed or deleted through
 * [YouVersionApi.notes][com.youversion.platform.core.api.YouVersionApi.notes] reloads the markers and the chapter's
 * highlights, since a note's color can set them.
 *
 * A marker is blue on a verse without a highlight and a translucent gray over one.
 *
 * The markers are verse indicators, so this overload takes neither `verseIndicatorStyle` nor `onVerseIndicatorTap`.
 * To mark verses another way, use the [BibleText] overload that takes `verseIndicatorStyle` instead.
 *
 * [onNoteIndicatorTap] has no default, so a call without it, including one whose trailing lambda is
 * [onBlocksChange], keeps resolving to the overload without it.
 *
 * @param onNoteIndicatorTap Callback invoked when a marker is tapped, with its verse and every note attached to that
 * verse, newest first. The tap does not reach [onVerseTap].
 */
@Composable
public fun BibleText(
    reference: BibleReference,
    textOptions: BibleTextOptions = BibleTextOptions(),
    selectedVerses: Set<BibleReference> = emptySet(),
    onVerseSelectedChange: (Set<BibleReference>) -> Unit = {},
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)? = null,
    onFootnoteTap: ((reference: BibleReference, footNotes: List<AnnotatedString>) -> Unit)? = null,
    placeholder: @Composable (BibleTextLoadingPhase) -> Unit = { StandardPlaceholder(it) },
    onStateChange: (BibleTextLoadingPhase) -> Unit = {},
    onBlocksChange: (List<BibleTextBlock>) -> Unit = {},
    onNoteIndicatorTap: (reference: BibleReference, notes: List<Note>) -> Unit,
) {
    val chapterNotes = rememberBibleChapterNotes(reference = reference)
    val noteIndicators = rememberBibleNoteIndicators(chapterNotes = chapterNotes, textOptions = textOptions)
    BibleTextContent(
        reference = reference,
        textOptions = textOptions,
        selectedVerses = selectedVerses,
        onVerseSelectedChange = onVerseSelectedChange,
        onVerseTap = onVerseTap,
        onFootnoteTap = onFootnoteTap,
        placeholder = placeholder,
        onStateChange = onStateChange,
        onBlocksChange = onBlocksChange,
        verseIndicatorStyle = noteIndicators::style,
        onVerseIndicatorTap = { verse ->
            chapterNotes?.notes(verse)?.takeIf { it.isNotEmpty() }?.let { onNoteIndicatorTap(verse, it) }
        },
    )
}

@Composable
private fun BibleTextContent(
    reference: BibleReference,
    textOptions: BibleTextOptions,
    selectedVerses: Set<BibleReference>,
    onVerseSelectedChange: (Set<BibleReference>) -> Unit,
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)?,
    onFootnoteTap: ((reference: BibleReference, footNotes: List<AnnotatedString>) -> Unit)?,
    placeholder: @Composable (BibleTextLoadingPhase) -> Unit,
    onStateChange: (BibleTextLoadingPhase) -> Unit,
    onBlocksChange: (List<BibleTextBlock>) -> Unit,
    verseIndicatorStyle: ((BibleReference) -> BibleVerseIndicatorStyle?)?,
    onVerseIndicatorTap: ((BibleReference) -> Unit)?,
) {
    val blocksState = rememberBibleTextBlocksState(reference = reference, textOptions = textOptions)

    LaunchedEffect(blocksState.loadingPhase) {
        onStateChange(blocksState.loadingPhase)
    }

    LaunchedEffect(blocksState.blocks) {
        if (blocksState.loadingPhase == BibleTextLoadingPhase.SUCCESS) {
            onBlocksChange(blocksState.blocks)
        }
    }

    if (blocksState.loadingPhase != BibleTextLoadingPhase.SUCCESS) {
        placeholder(blocksState.loadingPhase)
    } else {
        ProvideVersionDirection(isRightToLeft = blocksState.isVersionRightToLeft) {
            CompositionLocalProvider(LocalVerseIndicatorTargets provides blocksState.verseIndicatorTargets) {
                Column {
                    blocksState.visibleBlocks.indices.forEach { index ->
                        BibleBlockContent(
                            visibleBlocks = blocksState.visibleBlocks,
                            index = index,
                            textOptions = blocksState.textOptions,
                            selectedVerses = selectedVerses,
                            highlights = blocksState.highlights,
                            onVerseTap = onVerseTap,
                            onFootnoteTap = onFootnoteTap,
                            verseIndicatorStyle = verseIndicatorStyle,
                            onVerseIndicatorTap = onVerseIndicatorTap,
                        )
                    }
                }
            }
        }
    }
}

internal fun BibleReference.Companion.fromAnnotation(annotation: String): BibleReference {
    val split = annotation.split(":")
    return BibleReference(
        versionId = split[0].toInt(),
        bookUSFM = split[1],
        chapter = split[2].toInt(),
        verse = split[3].toInt(),
    )
}

/**
 * Returns one merged character range per verse [isIncluded] accepts, spanning from the first annotation start
 * to the last annotation end for that verse.
 */
private fun AnnotatedString.mergedVerseRanges(isIncluded: (BibleReference) -> Boolean): List<IntRange> =
    getStringAnnotations(
        tag = BibleReferenceAttribute.NAME,
        start = 0,
        end = length,
    ).filter { annotation ->
        isIncluded(BibleReference.fromAnnotation(annotation.item))
    }.groupBy { it.item }
        .map { (_, annotations) ->
            annotations.first().start until annotations.last().end
        }

/** Returns one merged character range per selected verse. */
internal fun AnnotatedString.selectedCharacterRanges(selectedVerses: Set<BibleReference>): List<IntRange> {
    if (selectedVerses.isEmpty()) return emptyList()

    return mergedVerseRanges { reference -> selectedVerses.any { it.overlaps(reference) } }
}

/** Returns one merged character range per verse [focusedReference] covers. */
internal fun AnnotatedString.focusedCharacterRanges(focusedReference: BibleReference): List<IntRange> =
    mergedVerseRanges { reference -> focusedReference.contains(reference) }

/**
 * The text with everything outside [focusedRanges] repainted in [dimmedColor], so the verse in focus is told
 * apart from the ones it shares a block with rather than the block standing out whole.
 */
internal fun AnnotatedString.dimmedOutside(
    focusedRanges: List<IntRange>,
    dimmedColor: Color,
): AnnotatedString {
    val dimmedStyle = SpanStyle(color = dimmedColor)

    return buildAnnotatedString {
        append(this@dimmedOutside)

        var start = 0
        focusedRanges.sortedBy { it.first }.forEach { range ->
            if (range.first > start) addStyle(dimmedStyle, start, range.first)
            start = maxOf(start, range.last + 1)
        }
        if (start < length) addStyle(dimmedStyle, start, length)
    }
}

/**
 * The text recolored over its highlights as the Swift SDK does. In a light theme a dark highlight turns its verse
 * white, so it stays readable, footnote icons included. Over any other highlight the verse number takes the full
 * [textColor] rather than its muted color. [highlightedRanges] are the ranges and colors from
 * [highlightedCharacterRanges], before any dimming.
 */
internal fun AnnotatedString.withHighlightTextColors(
    highlightedRanges: List<Pair<IntRange, Color>>,
    textColor: Color,
    isDarkTheme: Boolean,
): AnnotatedString {
    if (highlightedRanges.isEmpty()) return this
    val verseLabels =
        getStringAnnotations(tag = BibleTextCategoryAttribute.NAME, start = 0, end = length)
            .filter { it.item == BibleTextCategory.VERSE_LABEL.name }
    val whiteRanges =
        highlightedRanges.filter { (_, color) -> !isDarkTheme && color.isDarkHighlight() }.map { it.first }
    return buildAnnotatedString {
        append(this@withHighlightTextColors)
        highlightedRanges.forEach { (range, color) ->
            if (range in whiteRanges) {
                addStyle(SpanStyle(color = Color.White), range.first, range.last + 1)
            } else {
                verseLabels
                    .filter { it.start >= range.first && it.end <= range.last + 1 }
                    .forEach { addStyle(SpanStyle(color = textColor), it.start, it.end) }
            }
        }
    }.mapAnnotations { annotation ->
        val isFootnoteImage = (annotation.item as? StringAnnotation)?.value == FOOTNOTE_IMAGE_ID
        if (isFootnoteImage && whiteRanges.any { annotation.start in it }) {
            AnnotatedString.Range(
                StringAnnotation(FOOTNOTE_IMAGE_ON_DARK_HIGHLIGHT_ID),
                annotation.start,
                annotation.end,
                annotation.tag,
            )
        } else {
            annotation
        }
    }
}

/**
 * Resolves the cached highlights overlapping [reference] into the colors to draw behind the text,
 * mixing each one into [readerColorScheme] so that a dark reader theme tones them down instead of
 * letting them overwhelm the text they sit behind.
 *
 * Highlights whose stored color is not valid hex are dropped. When the server returns more than one highlight for the
 * same reference, such as a highlight and a note's color on one verse, the first one is drawn, as on iOS.
 */
internal fun highlightColorsForReference(
    cachedHighlights: List<BibleHighlight>,
    reference: BibleReference,
    readerColorScheme: ReaderColorScheme,
): Map<BibleReference, Color> =
    cachedHighlights
        .asSequence()
        .filter { it.bibleReference.overlaps(reference) }
        .mapNotNull { cached ->
            cached.hexColor.toHighlightColorOrNull()?.let { color ->
                cached.bibleReference to readerColorScheme.mixedHighlightColor(color)
            }
        }.distinctBy { it.first }
        .toMap()

/**
 * Returns one merged character range per highlighted verse, paired with its highlight color,
 * spanning from the first annotation start to the last annotation end for that verse.
 *
 * When a verse matches more than one highlight, the first overlapping entry in [highlights] wins.
 */
internal fun AnnotatedString.highlightedCharacterRanges(
    highlights: Map<BibleReference, Color>,
): List<Pair<IntRange, Color>> {
    if (highlights.isEmpty()) return emptyList()

    return getStringAnnotations(
        tag = BibleReferenceAttribute.NAME,
        start = 0,
        end = length,
    ).mapNotNull { annotation ->
        val reference = BibleReference.fromAnnotation(annotation.item)
        val color = highlights.entries.firstOrNull { it.key.overlaps(reference) }?.value
        color?.let { annotation to it }
    }.groupBy { (annotation, _) -> annotation.item }
        .map { (_, entries) ->
            val annotations = entries.map { it.first }
            val range = annotations.first().start until annotations.last().end
            range to entries.first().second
        }
}

/**
 * Computes the horizontal `[left, right]` span of a highlight band on a single line, honoring text
 * direction.
 *
 * On the line where the highlight starts or ends, the corresponding boundary is the caret position
 * ([startCaretX] / [endCaretX]); on lines the highlight only passes through, that boundary extends to
 * the line's leading or trailing text edge ([lineLeft] / [lineRight]) so a wrapped highlight reads as
 * one continuous band that stops at the text rather than filling the container width. Taking the
 * min/max keeps the span valid for right-to-left text, where the start caret sits to the right of the
 * end caret.
 */
internal fun highlightLineSpan(
    isRtl: Boolean,
    isStartLine: Boolean,
    isEndLine: Boolean,
    startCaretX: Float,
    endCaretX: Float,
    lineLeft: Float,
    lineRight: Float,
): Pair<Float, Float> {
    val leadingEdge = if (isRtl) lineRight else lineLeft
    val trailingEdge = if (isRtl) lineLeft else lineRight
    val startEdge = if (isStartLine) startCaretX else leadingEdge
    val endEdge = if (isEndLine) endCaretX else trailingEdge
    return minOf(startEdge, endEdge) to maxOf(startEdge, endEdge)
}

/**
 * Parses a `#RGB`, `#RRGGBB` or `#AARRGGBB` hex string (as stored on [com.youversion.platform.core.highlights.models.BibleHighlight.hexColor])
 * into a Compose [Color], or returns null when the string is not valid hex. Three- and six-digit values are treated as
 * fully opaque, and `#abc` reads as `#aabbcc`, as in the Swift SDK.
 *
 * An eight-digit value parses with its alpha, but every highlight goes through
 * [ReaderColorScheme.mixedHighlightColor] before it is painted, which drops that alpha. So the alpha
 * survives parsing and never reaches the page.
 */
internal fun String.toHighlightColorOrNull(): Color? {
    val rgb = highlightRgbOrNull(this) ?: return null
    return if (removePrefix("#").length == 8) Color(removePrefix("#").toLong(radix = 16)) else Color(0xFF000000L or rgb)
}

/**
 * One rectangle per line that [range] covers, spanning the range's share of that line at the line's full height.
 * Lines the range only passes through stop at the text's edges, and the end line stops at the last character's
 * glyph rather than at the caret after it, which on a wrap would sit at the start of the next line. Each line also
 * widens to every selected glyph on it, since opposite-direction text can place them beyond the first and last.
 */
internal fun TextLayoutResult.rangeLineRects(range: IntRange): List<Rect> {
    val startLine = getLineForOffset(range.first)
    val endLine = getLineForOffset(range.last)
    val startCaretX = getHorizontalPosition(range.first, true)
    val lastCharBounds = getBoundingBox(range.last)
    return (startLine..endLine).map { line ->
        val isRtl = getParagraphDirection(getLineStart(line)) == ResolvedTextDirection.Rtl
        val (left, right) =
            highlightLineSpan(
                isRtl = isRtl,
                isStartLine = line == startLine,
                isEndLine = line == endLine,
                startCaretX = startCaretX,
                endCaretX = if (isRtl) lastCharBounds.left else lastCharBounds.right,
                lineLeft = getLineLeft(line),
                lineRight = getLineRight(line),
            )
        val glyphStart = maxOf(range.first, getLineStart(line))
        val glyphEnd = minOf(range.last + 1, getLineEnd(line, visibleEnd = true))
        val glyphs = if (glyphStart < glyphEnd) getPathForRange(glyphStart, glyphEnd).getBounds() else null
        Rect(
            left = minOf(left, glyphs?.left ?: left),
            top = getLineTop(line),
            right = maxOf(right, glyphs?.right ?: right),
            bottom = getLineBottom(line),
        )
    }
}

/**
 * Draws a continuous filled background rectangle behind every text line that contains characters in
 * [highlightedRanges]. Interior wrapped lines span the full width of their text so the highlight appears
 * as a single unbroken color rather than per-character backgrounds that would look jagged at line breaks.
 */
private fun DrawScope.drawHighlightBackgrounds(
    layoutResult: TextLayoutResult,
    highlightedRanges: List<Pair<IntRange, Color>>,
) {
    highlightedRanges
        .filterNot { (range, _) -> range.isEmpty() }
        .forEach { (range, color) ->
            layoutResult.rangeLineRects(range).forEach { rect ->
                drawRect(color = color, topLeft = rect.topLeft, size = rect.size)
            }
        }
}

/**
 * Draws thin underlines at the bottom of each text line that contains characters in [selectedRanges].
 */
private fun DrawScope.drawSelectionUnderlines(
    layoutResult: TextLayoutResult,
    selectedRanges: List<IntRange>,
    color: Color,
) {
    selectedRanges
        .filterNot { it.isEmpty() }
        .forEach { range ->
            layoutResult.rangeLineRects(range).forEach { rect ->
                drawLine(
                    color = color,
                    start = rect.bottomLeft,
                    end = rect.bottomRight,
                    strokeWidth = 0.5.dp.toPx(),
                )
            }
        }
}

/**
 * Draws one block of Bible text, with its own selection, highlight and footnote handling.
 *
 * [isFirstBlock] and [previousMarginBottom] place the block against the one before it, so a caller emitting
 * blocks one at a time has to supply them from its own position in the chapter.
 *
 * A block holds a whole paragraph, which is often more than one verse, so a non-null [focusedReference] draws
 * the verses outside it at [unfocusedAlpha] rather than leaving the paragraph lit up whole.
 *
 * A verse number [verseIndicatorStyle] gives a style to is drawn as an indicator. When [onVerseIndicatorTap] is set,
 * each indicator also gets a tap target laid over the text, so a tap on it reaches [onVerseIndicatorTap] rather
 * than [onClick] even where the target overlaps neighboring text.
 */
@Composable
internal fun BibleTextBlock(
    block: BibleTextBlock,
    blockIndex: Int,
    textOptions: BibleTextOptions,
    isFirstBlock: Boolean,
    previousMarginBottom: Dp,
    selectedVerses: Set<BibleReference>,
    highlights: Map<BibleReference, Color>,
    focusedReference: BibleReference? = null,
    unfocusedAlpha: Float = 1f,
    layoutState: BibleTextLayoutState? = null,
    verseIndicatorStyle: ((BibleReference) -> BibleVerseIndicatorStyle?)? = null,
    onVerseIndicatorTap: ((BibleReference) -> Unit)? = null,
    onClick: (position: Offset, layoutResult: TextLayoutResult) -> Unit,
) {
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Adjacent blocks share whichever margin is bigger instead of stacking both, mirroring
    // how CSS collapses margins; the topmost block gets no top margin at all.
    val marginTop = if (isFirstBlock) 0.dp else maxOf(0.dp, block.marginTop - previousMarginBottom)
    val marginBottom =
        block.marginBottom + textOptions.extraLeading.dp + (textOptions.paragraphSpacing ?: 0.sp).value.dp
    val startPadding = (8 * block.headIndent).dp
    val origin =
        with(LocalDensity.current) {
            val x = if (LocalLayoutDirection.current == LayoutDirection.Ltr) startPadding.roundToPx() else 0
            Offset(x.toFloat(), marginTop.roundToPx().toFloat())
        }
    DisposableEffect(layoutState, blockIndex) {
        onDispose { layoutState?.remove(blockIndex, textLayoutResult) }
    }

    val selectionColor = textOptions.selectionColor ?: DefaultSelectionColor

    val markedNumbers = verseIndicatorStyle?.let { block.text.verseIndicators(it) }.orEmpty()
    val (baseText, indicators) = remember(block.text, markedNumbers) { block.text.withVerseIndicators(markedNumbers) }

    val selectedRanges =
        remember(baseText, selectedVerses) {
            baseText.selectedCharacterRanges(selectedVerses)
        }

    val textColor = textOptions.resolvedTextColor()

    val focusedRanges =
        remember(baseText, focusedReference) {
            focusedReference?.let { baseText.focusedCharacterRanges(it) }.orEmpty()
        }

    val isDarkTheme = MaterialTheme.readerColorScheme.isDark
    val paintedIndicators =
        remember(indicators, highlights, isDarkTheme, focusedReference, focusedRanges, unfocusedAlpha) {
            indicators.map { indicator ->
                val highlightColor = highlights.entries.firstOrNull { it.key.overlaps(indicator.reference) }?.value
                indicator.painted(
                    isInFocus =
                        focusedReference == null ||
                            focusedRanges.any { it.first <= indicator.range.first && it.last >= indicator.range.last },
                    unfocusedAlpha = unfocusedAlpha,
                    isOnDarkHighlight = !isDarkTheme && highlightColor?.isDarkHighlight() == true,
                )
            }
        }

    val verseHighlights = remember(baseText, highlights) { baseText.highlightedCharacterRanges(highlights) }

    val text =
        remember(
            baseText,
            verseHighlights,
            isDarkTheme,
            focusedReference,
            focusedRanges,
            unfocusedAlpha,
            textColor,
            paintedIndicators,
        ) {
            val highlightedText = baseText.withHighlightTextColors(verseHighlights, textColor, isDarkTheme)
            if (focusedReference == null) {
                highlightedText
            } else {
                highlightedText.dimmedOutside(focusedRanges, textColor.copy(alpha = textColor.alpha * unfocusedAlpha))
            }.withIndicatorColors(paintedIndicators)
        }

    val highlightedRanges =
        remember(verseHighlights, focusedReference, focusedRanges, unfocusedAlpha) {
            verseHighlights.map { (range, color) ->
                val isInFocus =
                    focusedReference == null ||
                        focusedRanges.any { it.first <= range.first && it.last >= range.last }
                range to if (isInFocus) color else color.copy(alpha = color.alpha * unfocusedAlpha)
            }
        }

    Box(contentAlignment = AbsoluteAlignment.TopLeft) {
        Text(
            text = text,
            textAlign = block.alignment,
            lineHeight = textOptions.resolvedLineHeight,
            color = textOptions.textColor ?: Color.Unspecified,
            style =
                LocalTextStyle.current.copy(
                    // Swift fakes this with repeated non-breaking spaces (3 per unit, capped at 24)
                    // because AttributedString has no first-line indent; Compose has the real thing,
                    // sized to match at a nbsp's typical width of 0.25em.
                    textIndent =
                        TextIndent(
                            firstLine =
                                textOptions.fontSize * 0.25f *
                                    (block.firstLineHeadIndent * 3).coerceIn(0, 24),
                        ),
                ),
            modifier =
                Modifier
                    .padding(
                        start = startPadding,
                        top = marginTop,
                        bottom = marginBottom,
                    ).fillMaxWidth()
                    .drawWithContent {
                        textLayoutResult?.let { drawHighlightBackgrounds(it, highlightedRanges) }
                        textLayoutResult?.let { drawVerseIndicators(it, paintedIndicators) }
                        drawContent()
                        textLayoutResult?.let { drawSelectionUnderlines(it, selectedRanges, selectionColor) }
                    }.pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { position ->
                                textLayoutResult?.let { layoutResult ->
                                    onClick(position, layoutResult)
                                }
                            },
                        )
                    },
            onTextLayout = { result ->
                textLayoutResult = result
                layoutState?.place(blockIndex, PlacedBlock(block.text, result, origin))
            },
            inlineContent = textOptions.inlineContentMap,
        )
        val layoutResult = textLayoutResult
        if (onVerseIndicatorTap != null && layoutResult != null && layoutResult.layoutInput.text.text == text.text) {
            val targets = LocalVerseIndicatorTargets.current ?: remember { VerseIndicatorTargets() }
            Box(modifier = Modifier.matchParentSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
                paintedIndicators.forEach { indicator ->
                    VerseIndicatorTarget(
                        indicator = indicator,
                        layoutResult = layoutResult,
                        origin = origin,
                        targets = targets,
                        onTap = onVerseIndicatorTap,
                    )
                }
            }
        }
    }
}

/** Draws one block of Bible text laid out as a table, for the blocks that carry rows rather than a single run. */
@Composable
internal fun BibleTableBlock(
    block: BibleTextBlock,
    textOptions: BibleTextOptions,
    selectedVerses: Set<BibleReference>,
    highlights: Map<BibleReference, Color>,
    focusedReference: BibleReference? = null,
    unfocusedAlpha: Float = 1f,
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)?,
) {
    val selectionColor = textOptions.selectionColor ?: DefaultSelectionColor

    Column(
        modifier = Modifier.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val numCols = block.rows.maxOfOrNull { it.size } ?: 0
        block.rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                for (i in 0 until numCols) {
                    val cellText = row.getOrNull(i) ?: AnnotatedString("")
                    val selectedRanges =
                        remember(cellText, selectedVerses) {
                            cellText.selectedCharacterRanges(selectedVerses)
                        }
                    var cellLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                    val underlineModifier =
                        Modifier.drawWithContent {
                            drawContent()
                            val layoutResult = cellLayoutResult ?: return@drawWithContent
                            drawSelectionUnderlines(layoutResult, selectedRanges, selectionColor)
                        }
                    if (i == 0) {
                        Box(modifier = Modifier.weight(1f)) {
                            BibleTableCell(
                                cellText = cellText,
                                textOptions = textOptions,
                                selectedVerses = selectedVerses,
                                highlights = highlights,
                                focusedReference = focusedReference,
                                unfocusedAlpha = unfocusedAlpha,
                                onVerseTap = onVerseTap,
                            )
                        }
                    } else {
                        Box {
                            BibleTableCell(
                                cellText = cellText,
                                textOptions = textOptions,
                                selectedVerses = selectedVerses,
                                highlights = highlights,
                                focusedReference = focusedReference,
                                unfocusedAlpha = unfocusedAlpha,
                                onVerseTap = onVerseTap,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BibleTableCell(
    cellText: AnnotatedString,
    textOptions: BibleTextOptions,
    selectedVerses: Set<BibleReference>,
    highlights: Map<BibleReference, Color>,
    focusedReference: BibleReference? = null,
    unfocusedAlpha: Float = 1f,
    onVerseTap: ((reference: BibleReference, position: Offset) -> Unit)?,
) {
    var cellLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val selectionColor = textOptions.selectionColor ?: DefaultSelectionColor
    val textColor = textOptions.resolvedTextColor()
    val selectedRanges =
        remember(cellText, selectedVerses) {
            cellText.selectedCharacterRanges(selectedVerses)
        }
    val highlightedRanges =
        remember(cellText, highlights) {
            cellText.highlightedCharacterRanges(highlights)
        }
    val isDarkTheme = MaterialTheme.readerColorScheme.isDark
    val text =
        remember(cellText, highlightedRanges, isDarkTheme, focusedReference, unfocusedAlpha, textColor) {
            val highlightedText = cellText.withHighlightTextColors(highlightedRanges, textColor, isDarkTheme)
            if (focusedReference == null) {
                highlightedText
            } else {
                highlightedText.dimmedOutside(
                    focusedRanges = cellText.focusedCharacterRanges(focusedReference),
                    dimmedColor = textColor.copy(alpha = textColor.alpha * unfocusedAlpha),
                )
            }
        }

    Text(
        text = text,
        lineHeight = textOptions.resolvedLineHeight,
        color = textOptions.textColor ?: Color.Unspecified,
        modifier =
            Modifier
                .drawWithContent {
                    cellLayoutResult?.let { drawHighlightBackgrounds(it, highlightedRanges) }
                    drawContent()
                    cellLayoutResult?.let { drawSelectionUnderlines(it, selectedRanges, selectionColor) }
                }.pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { position ->
                            cellLayoutResult?.let { layoutResult ->
                                val characterIndex = layoutResult.getOffsetForPosition(position)
                                val tappedRef =
                                    cellText
                                        .getStringAnnotations(
                                            tag = BibleReferenceAttribute.NAME,
                                            start = characterIndex,
                                            end = characterIndex,
                                        ).firstOrNull()
                                        ?.item
                                        ?.let { BibleReference.fromAnnotation(it) }

                                if (tappedRef != null) {
                                    onVerseTap?.invoke(tappedRef, position)
                                }
                            }
                        },
                    )
                },
        onTextLayout = { cellLayoutResult = it },
    )
}

@Composable
internal fun StandardPlaceholder(phase: BibleTextLoadingPhase) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        when (phase) {
            BibleTextLoadingPhase.INACTIVE -> {}

            BibleTextLoadingPhase.LOADING -> {
                CircularProgressIndicator()
            }

            BibleTextLoadingPhase.NOT_PERMITTED -> {
                PlaceholderMessage(
                    icon = LockIcon,
                    iconContentDescription = stringResource(R.string.placeholder_version_unavailable_icon_content_desc),
                    message = stringResource(R.string.version_unavailable_auto_selected_message),
                )
            }

            BibleTextLoadingPhase.FAILED -> {
                PlaceholderMessage(
                    icon = WifiExclamationIcon,
                    iconContentDescription = stringResource(R.string.placeholder_offline_icon_content_desc),
                    message = stringResource(R.string.offline_connection_lost_message),
                )
            }

            BibleTextLoadingPhase.SUCCESS -> {}
        }
    }
}

@Composable
private fun PlaceholderMessage(
    icon: ImageVector,
    iconContentDescription: String,
    message: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ).padding(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = iconContentDescription,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
