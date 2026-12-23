package com.youversion.platform.ui.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.notes.api.NotesApi
import com.youversion.platform.core.notes.domain.BibleChapterNotes
import com.youversion.platform.core.notes.domain.BibleChapterNotesRepository
import com.youversion.platform.ui.R

private val NoteIndicatorColor = Color(red = 0.35f, green = 0.62f, blue = 0.86f, alpha = 0.55f)
private val HighlightedNoteIndicatorColor = Color(0xFF8E8E93).copy(alpha = 0.25f)

/**
 * The verse indicators that mark the signed-in user's notes in one chapter. Build one with [rememberBibleNoteIndicators]
 * and pass [style] as a verse indicator style.
 */
@PlatformInternalApi
@Immutable
public class BibleNoteIndicators internal constructor(
    private val chapterNotes: BibleChapterNotes?,
    private val numberColor: Color,
    private val accessibilityLabelFormat: String,
) {
    /** The indicator for [reference]'s number, or null when no note is attached to it. */
    public fun style(reference: BibleReference): BibleVerseIndicatorStyle? {
        if (chapterNotes == null || chapterNotes.notes(reference).isEmpty()) return null
        return BibleVerseIndicatorStyle(
            backgroundColor =
                if (chapterNotes.isHighlighted(reference)) HighlightedNoteIndicatorColor else NoteIndicatorColor,
            foregroundColor = numberColor,
            contentDescription = accessibilityLabelFormat.format(reference.verseStart ?: reference.asUSFM),
        )
    }
}

/** The indicators marking each verse [chapterNotes] has a note on, drawn in [textOptions]' text color. */
@PlatformInternalApi
@Composable
public fun rememberBibleNoteIndicators(
    chapterNotes: BibleChapterNotes?,
    textOptions: BibleTextOptions = BibleTextOptions(),
): BibleNoteIndicators {
    val numberColor = textOptions.resolvedTextColor()
    val accessibilityLabelFormat = stringResource(R.string.notes_verse_indicator_accessibility_label)
    return remember(chapterNotes, numberColor, accessibilityLabelFormat) {
        BibleNoteIndicators(chapterNotes, numberColor, accessibilityLabelFormat)
    }
}

/**
 * The signed-in user's notes in the chapter holding [reference], as [BibleChapterNotesRepository.chapterNotes] loads
 * them: `null` until they have loaded, and again once the user signs out, another account signs in, or the notes
 * permission is lost; none, marked as failed, once the server refused access. They load and stay loaded for as long as
 * this is composed, also while its lifecycle is stopped, so a restart never drops them.
 */
@Composable
internal fun rememberBibleChapterNotes(
    reference: BibleReference,
    notesApi: NotesApi = YouVersionApi.notes,
): BibleChapterNotes? {
    val highlightsRepository: BibleHighlightsRepository = PlatformKoinGraph.koinApplication.koin.get()
    val repository =
        remember(notesApi, highlightsRepository) { BibleChapterNotesRepository(notesApi, highlightsRepository) }
    val chapterNotesFlow =
        remember(repository, reference.versionId, reference.bookUSFM, reference.chapter) {
            repository.chapterNotes(reference)
        }
    val chapterNotes by chapterNotesFlow.collectAsState(initial = null)
    return chapterNotes
}
