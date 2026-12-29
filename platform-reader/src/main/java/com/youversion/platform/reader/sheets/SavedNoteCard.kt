package com.youversion.platform.reader.sheets

import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youversion.platform.core.highlights.models.highlightRgbOrNull
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.notes.models.NoteStatus
import com.youversion.platform.reader.components.rememberIsReducedMotion
import com.youversion.platform.ui.theme.readerColorScheme
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt
import com.youversion.platform.ui.R as UiR

private const val SAVED_NOTE_COLLAPSED_MAX_LINES = 6
private const val PRESSED_SCALE = 0.98f
private const val PRESSED_ALPHA = 0.8f
private const val PRESS_IN_MILLIS = 160
private const val PRESS_OUT_MILLIS = 120
private const val PASSAGE_MARK = "\uE000"

private val noteTimeRegex =
    Regex("""(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:?\d{2})?""")

/**
 * A saved note on its passage [referenceTitle]: its title with the passage in bold, its visibility, its text, and its
 * color and age, a footer left out when it has neither a color nor a readable time. When [isInteractive], tapping it
 * calls [onClick] to edit it, shrinking slightly while pressed, or only dimming when animations are off, and its
 * accessibility action calls [onDelete]; otherwise it can only be read. It is outlined, at the same size, while it has
 * keyboard or D-pad focus itself, not while its More button does. None of its controls work unless [isEnabled], which
 * is false while the sheet is busy, while the view the card is in is being left, and while the card leaves the list.
 * [isInitiallyExpanded] and [onExpandedChange] are its [SavedNoteText]'s.
 */
@Composable
internal fun SavedNoteCard(
    note: Note,
    referenceTitle: String,
    isEnabled: Boolean,
    isInteractive: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isInitiallyExpanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
) {
    val shape = RoundedCornerShape(12.dp)
    val deleteLabel = stringResource(UiR.string.notes_delete)
    val readerColorScheme = MaterialTheme.readerColorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isReducedMotion = rememberIsReducedMotion()
    val pressFraction by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec =
            tween(durationMillis = if (isPressed) PRESS_IN_MILLIS else PRESS_OUT_MILLIS, easing = NoteSheetEasing),
        label = "saved_note_press",
    )
    val surfaceModifier =
        if (readerColorScheme.isDark) {
            Modifier.background(MaterialTheme.colorScheme.surface, shape)
        } else {
            Modifier
                .dropShadow(
                    shape = shape,
                    shadow =
                        Shadow(
                            radius = 12.dp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f),
                            offset = DpOffset(0.dp, 2.dp),
                        ),
                ).background(MaterialTheme.colorScheme.background, shape)
        }
    val focusModifier =
        if (isFocused) Modifier.border(2.dp, MaterialTheme.colorScheme.onBackground, shape) else Modifier
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("saved_note_card")
                .graphicsLayer {
                    if (isReducedMotion) {
                        alpha = 1f - pressFraction * (1f - PRESSED_ALPHA)
                    } else {
                        val scale = 1f - pressFraction * (1f - PRESSED_SCALE)
                        scaleX = scale
                        scaleY = scale
                    }
                }.then(surfaceModifier)
                .then(focusModifier)
                .clip(shape)
                .then(
                    if (isInteractive) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = isEnabled,
                            role = Role.Button,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                ).semantics(mergeDescendants = true) {
                    if (isInteractive && isEnabled) {
                        customActions =
                            listOf(
                                CustomAccessibilityAction(deleteLabel) {
                                    onDelete()
                                    true
                                },
                            )
                    }
                }.padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = addedNoteTitle(stringResource(UiR.string.notes_added_note_on, PASSAGE_MARK), referenceTitle),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f).testTag("saved_note_title"),
            )
            NoteVisibilityPill(isPublic = note.status == NoteStatus.PUBLIC)
        }
        if (note.content.isNotEmpty()) {
            SavedNoteText(
                text = note.content,
                isEnabled = isEnabled,
                isInitiallyExpanded = isInitiallyExpanded,
                onExpandedChange = onExpandedChange,
            )
        }
        val colorRgb = note.color?.let(::highlightRgbOrNull)
        val createdMillis = note.createdTime?.let(::noteTimeMillis)
        if (colorRgb != null || createdMillis != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth(),
            ) {
                colorRgb?.let { rgb ->
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(readerColorScheme.mixedHighlightColor(Color(0xFF000000L or rgb)))
                                .testTag("saved_note_color"),
                    )
                }
                createdMillis?.let { NoteAge(it) }
            }
        }
    }
}

/**
 * [template], a translated sentence with [PASSAGE_MARK] where the passage goes, with [passage] set in bold there. The
 * mark rather than the passage's text is looked for, so text elsewhere in the sentence that reads like the passage is
 * left alone, whatever the language. A sentence without the mark is shown as it is.
 */
internal fun addedNoteTitle(
    template: String,
    passage: String,
): AnnotatedString =
    buildAnnotatedString {
        template.split(PASSAGE_MARK).forEachIndexed { index, part ->
            if (index > 0) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(passage) }
            append(part)
        }
    }

/**
 * The Private/Public pill, a switch when [onToggle] is given and a label otherwise. It grows with the font size, and
 * as a switch fades and stops toggling while not [isEnabled].
 */
@Composable
internal fun NoteVisibilityPill(
    isPublic: Boolean,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    onToggle: (() -> Unit)? = null,
) {
    val shape = CircleShape
    val borderColor =
        if (MaterialTheme.readerColorScheme.isDark) {
            MaterialTheme.colorScheme.outline
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    val interactionSource = remember { MutableInteractionSource() }
    val toggleModifier =
        if (onToggle == null) {
            Modifier
        } else {
            Modifier
                .alpha(if (isEnabled) 1f else 0.5f)
                .toggleable(
                    value = isPublic,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = isEnabled,
                    role = Role.Switch,
                    onValueChange = { onToggle() },
                ).testTag("note_visibility_toggle")
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
            modifier
                .then(toggleModifier)
                .heightIn(min = 24.dp)
                .clip(shape)
                .border(1.dp, borderColor, shape)
                .indication(interactionSource, ripple())
                .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Icon(
            imageVector = if (isPublic) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(if (isPublic) UiR.string.notes_public else UiR.string.notes_private),
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/**
 * A saved note's [text], cut off at six lines. When it runs past six lines, a More button expands it in place and
 * becomes Less, which collapses it again, without opening the note for editing. The text's height animates between
 * the two, carrying the button with it; while collapsing, the full text stays visible behind the shrinking edge and
 * the ellipsis appears once the note has shrunk to six lines. A note that stops running past six lines, such as when
 * the drawer widens, returns to collapsed with no button. The button works only while [isEnabled] and fades to half
 * opacity otherwise.
 *
 * A [text] shown for the first time, in place of another, or after activity recreation starts expanded, with a Less
 * button, when [isInitiallyExpanded] and it runs past six lines, and collapsed otherwise. [onExpandedChange] is told
 * each time the button expands or collapses the note, and when the note returns to collapsed because it fits six lines,
 * so the caller can save whether it is expanded.
 *
 * The button is composed from the text's own layout, in the same layout pass, so a newly shown card has its final
 * height from its first frame, and a scroll position restored around it is not cut short by a button that arrives late.
 * A [text] that replaces another in a card already shown animates to its new height instead. The note cannot be asked
 * for intrinsic sizes.
 */
@Composable
internal fun SavedNoteText(
    text: String,
    isEnabled: Boolean,
    isInitiallyExpanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
) {
    var isExpanded by remember(text) { mutableStateOf(isInitiallyExpanded) }
    var isOverflowing by remember(text) { mutableStateOf(false) }
    var isClamped by remember(text) { mutableStateOf(!isExpanded) }
    var collapsedHeightPx by remember(text) { mutableIntStateOf(0) }
    val collapsingHeightModifier =
        if (!isExpanded && !isClamped) {
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, minOf(placeable.height, collapsedHeightPx)) { placeable.place(0, 0) }
            }
        } else {
            Modifier
        }
    val noteText =
        @Composable {
            Text(
                text = text,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = if (isClamped) SAVED_NOTE_COLLAPSED_MAX_LINES else Int.MAX_VALUE,
                overflow = if (isClamped) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier =
                    Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            if (!isExpanded && !isClamped && placeable.height <= collapsedHeightPx) {
                                isClamped = true
                            }
                            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                        }.animateContentSize()
                        .then(collapsingHeightModifier),
                onTextLayout = { layout ->
                    if (layout.lineCount >= SAVED_NOTE_COLLAPSED_MAX_LINES) {
                        collapsedHeightPx = layout.getLineBottom(SAVED_NOTE_COLLAPSED_MAX_LINES - 1).roundToInt()
                    }
                    if (isClamped) {
                        isOverflowing = layout.hasVisualOverflow
                    } else {
                        isOverflowing = layout.lineCount > SAVED_NOTE_COLLAPSED_MAX_LINES
                        if (!isOverflowing) {
                            isExpanded = false
                            isClamped = true
                            onExpandedChange(false)
                        }
                    }
                },
            )
        }
    val expandButton =
        @Composable {
            Text(
                text = stringResource(if (isExpanded) UiR.string.show_less else UiR.string.show_more),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (isEnabled) 1f else 0.5f),
                fontWeight = FontWeight.Bold,
                modifier =
                    Modifier.clickable(enabled = isEnabled, role = Role.Button) {
                        isExpanded = !isExpanded
                        if (isExpanded) {
                            isClamped = false
                        }
                        onExpandedChange(isExpanded)
                    },
            )
        }
    SubcomposeLayout(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(16.dp),
    ) { constraints ->
        val partConstraints = constraints.copyMaxDimensions()
        val textPlaceable = subcompose(SavedNoteTextPart.TEXT, noteText).single().measure(partConstraints)
        val buttonPlaceable =
            if (isOverflowing) {
                subcompose(SavedNoteTextPart.BUTTON, expandButton).single().measure(partConstraints)
            } else {
                null
            }
        val buttonTop = textPlaceable.height + 8.dp.roundToPx()
        val width = maxOf(textPlaceable.width, buttonPlaceable?.width ?: 0)
        val height = buttonPlaceable?.let { buttonTop + it.height } ?: textPlaceable.height
        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
            textPlaceable.placeRelative(0, 0)
            buttonPlaceable?.placeRelative(0, buttonTop)
        }
    }
}

/** The parts of a [SavedNoteText], in the order they are laid out. */
private enum class SavedNoteTextPart { TEXT, BUTTON }

/**
 * How long ago [createdMillis] was, abbreviated as the platform formats it, such as "3 hr. ago", and refreshed every
 * minute as the Swift SDK does. Accessibility services read it unabbreviated, such as "3 hours ago".
 */
@Composable
private fun NoteAge(createdMillis: Long) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DateUtils.MINUTE_IN_MILLIS)
            nowMillis = System.currentTimeMillis()
        }
    }
    val spokenAge = DateUtils.getRelativeTimeSpanString(createdMillis, nowMillis, DateUtils.MINUTE_IN_MILLIS).toString()
    Text(
        text =
            DateUtils
                .getRelativeTimeSpanString(
                    createdMillis,
                    nowMillis,
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ).toString(),
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.readerColorScheme.readerTextMutedColor,
        modifier = Modifier.semantics { contentDescription = spokenAge },
    )
}

/**
 * The epoch milliseconds of an ISO 8601 [text] the server sent, such as `2026-11-27T13:08:52.204Z`, with or without
 * fractional seconds and reading a missing offset as UTC, or null when it is not one. Parsed by hand because
 * `java.time` needs API 26.
 */
internal fun noteTimeMillis(text: String): Long? {
    val match = noteTimeRegex.matchEntire(text) ?: return null
    val (year, month, day, hour, minute, second, fraction, offset) = match.destructured
    val zoneId =
        if (offset.isEmpty() ||
            offset == "Z"
        ) {
            "UTC"
        } else {
            "GMT" + offset.replace(Regex("(\\d{2})(\\d{2})$"), "$1:$2")
        }
    val calendar = Calendar.getInstance(TimeZone.getTimeZone(zoneId))
    calendar.clear()
    calendar.set(year.toInt(), month.toInt() - 1, day.toInt(), hour.toInt(), minute.toInt(), second.toInt())
    return calendar.timeInMillis + fraction.padEnd(3, '0').take(3).toLong()
}
