package probe

import com.youversion.platform.core.notes.domain.BibleChapterNotesRepository

internal val commentAboveGetter: BibleChapterNotesRepository?
    // Not a @Composable getter.
    get() = null

internal val trailingCommentOnAnnotation: BibleChapterNotesRepository?
    @Suppress("RedundantNullableReturnType") // Not a @Composable getter.
    get() = null

internal val commentThenAnnotation: BibleChapterNotesRepository?
    // Not a @Composable getter.
    @Suppress("RedundantNullableReturnType")
    get() = null
