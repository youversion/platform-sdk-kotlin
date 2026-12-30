package com.youversion.platform.reader.screens.bible

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.youversion.platform.core.bibles.domain.BibleReference

/**
 * The list state of the chapter or book intro the reader shows, which keeps the reader's place in a chapter when the
 * screen is recreated or comes back from another screen. Any other chapter or intro opens at its top.
 *
 * Give it to a chapter's list only once the text has loaded, because a list with fewer items than the saved place loses
 * that place.
 *
 * @param introPassageId The book intro shown instead of [chapter], or `null` for none.
 */
@Composable
internal fun rememberChapterListState(
    chapter: BibleReference,
    introPassageId: String?,
): LazyListState {
    val passageKey = "${chapter.versionId}:${introPassageId ?: chapter.asUSFM}"
    return rememberSaveable(
        passageKey,
        saver =
            listSaver<LazyListState, Any>(
                save = { listOf(passageKey, it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset) },
                restore = { (savedKey, index, offset) ->
                    if (savedKey == passageKey) LazyListState(index as Int, offset as Int) else null
                },
            ),
    ) { LazyListState() }
}
