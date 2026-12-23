package com.youversion.platform.core.notes.domain

import co.touchlab.kermit.Logger
import com.youversion.platform.core.Config
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.api.YouVersionNetworkException
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.core.highlights.models.BibleHighlight
import com.youversion.platform.core.notes.api.NoteChanges
import com.youversion.platform.core.notes.api.NotesApi
import com.youversion.platform.core.notes.models.Note
import com.youversion.platform.core.users.model.YouVersionPermissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

private const val NOTES_PAGE_SIZE = 99

/**
 * The signed-in user's notes in one chapter as loaded for one session, with the highlights in that chapter that their
 * verse markers sit over.
 *
 * @property chapter The chapter the notes were loaded for.
 * @property sessionId The session the notes were loaded for.
 * @property changeCount The [NoteChanges.changeCount] the latest load reflects, set whether that load succeeded or
 *     failed, so a view can tell whether the notes have caught up with the note changes made so far.
 * @property hasLoadFailed Whether that load failed, leaving the notes an earlier one loaded, or none once the server
 *     refused access.
 */
@PlatformInternalApi
public class BibleChapterNotes(
    public val chapter: BibleReference,
    public val sessionId: String?,
    private val notes: List<Note>,
    private val highlights: List<BibleHighlight> = emptyList(),
    public val changeCount: Int,
    public val hasLoadFailed: Boolean = false,
) {
    /** The notes attached to any verse [references] cover, each note once, newest first. */
    public fun notes(references: Collection<BibleReference>): List<Note> =
        notes.filter { note ->
            note.references.orEmpty().any { attached -> references.any(attached::overlaps) }
        }

    /** The notes attached to a verse [reference] covers, newest first. */
    public fun notes(reference: BibleReference): List<Note> = notes(listOf(reference))

    /** Whether a highlight in the chapter covers [reference]. */
    public fun isHighlighted(reference: BibleReference): Boolean =
        highlights.any { it.bibleReference.overlaps(reference) }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BibleChapterNotes) return false
        return chapter == other.chapter &&
            sessionId == other.sessionId &&
            notes == other.notes &&
            highlights == other.highlights &&
            changeCount == other.changeCount &&
            hasLoadFailed == other.hasLoadFailed
    }

    override fun hashCode(): Int {
        var result = chapter.hashCode()
        result = 31 * result + sessionId.hashCode()
        result = 31 * result + notes.hashCode()
        result = 31 * result + highlights.hashCode()
        result = 31 * result + changeCount
        result = 31 * result + hasLoadFailed.hashCode()
        return result
    }

    override fun toString(): String =
        "BibleChapterNotes(chapter=$chapter, sessionId=$sessionId, notes=$notes, highlights=$highlights, " +
            "changeCount=$changeCount, hasLoadFailed=$hasLoadFailed)"
}

/**
 * Loads the signed-in user's notes one chapter at a time, for screens and components that mark the verses notes are
 * attached to.
 */
@PlatformInternalApi
public class BibleChapterNotesRepository internal constructor(
    private val notesApi: NotesApi,
    private val highlights: StateFlow<List<BibleHighlight>>,
    private val reloadHighlights: (BibleReference) -> Unit,
    private val configState: StateFlow<Config?>,
    private val currentSessionId: () -> String?,
    private val hasValidToken: suspend () -> Boolean,
    private val noteChangeCount: StateFlow<Int>,
) {
    /** A repository loading through [notesApi] that reads and reloads highlights through [highlightsRepository]. */
    public constructor(
        notesApi: NotesApi,
        highlightsRepository: BibleHighlightsRepository,
    ) : this(
        notesApi = notesApi,
        highlights = highlightsRepository.highlights,
        reloadHighlights = { highlightsRepository.ensureHighlightsForChapterLoaded(it, forceReload = true) },
        configState = YouVersionPlatformConfiguration.configState,
        currentSessionId = { YouVersionApi.currentSessionId },
        hasValidToken = { YouVersionApi.hasValidToken() },
        noteChangeCount = NoteChanges.changeCount,
    )

    private var lastLoaded: LoadedChapterNotes? = null

    /**
     * The notes in the chapter holding [reference] once every page of them has loaded for the current session, or
     * none, marked as failed, once the server refused access; `null` until either happens. Notes load only while a user is signed in and has granted
     * [READ_NOTES][YouVersionPermissions.READ_NOTES]. A refresh keeps the notes until it succeeds and a failed one
     * leaves them as they were, marked as failed at the change count it tried to catch up with. The server refusing
     * access clears them, marked the same way, so a view can tell a refused refresh from one that found no notes;
     * signing out, another account signing in, or losing the permission makes them `null`. Returning to the chapter
     * this repository last loaded successfully starts from those notes, so a failed reload keeps them, but a refusal
     * forgets them. A note change reported by [NoteChanges] reloads them and, with the highlights permission, the
     * chapter's highlights, since a note's color can set them.
     */
    public fun chapterNotes(reference: BibleReference): Flow<BibleChapterNotes?> {
        val chapter = BibleReference(reference.versionId, reference.bookUSFM, reference.chapter)
        return combine(loadedNotes(chapter), highlights, configState) { loaded, highlights, config ->
            loaded
                ?.takeIf { config.hasReadAccess && it.sessionId == currentSessionId() }
                ?.let {
                    BibleChapterNotes(
                        chapter = chapter,
                        sessionId = it.sessionId,
                        notes = it.notes,
                        highlights =
                            if (config.hasHighlightsAccess) {
                                highlights.filter { highlight -> highlight.bibleReference.overlaps(chapter) }
                            } else {
                                emptyList()
                            },
                        changeCount = it.changeCount,
                        hasLoadFailed = it.hasLoadFailed,
                    )
                }
        }.distinctUntilChanged()
    }

    private fun loadedNotes(chapter: BibleReference): Flow<LoadedChapterNotes?> =
        channelFlow {
            var current = lastLoaded?.takeIf { it.chapter == chapter }
            launch {
                noteChangeCount.drop(1).collect {
                    if (configState.value.hasHighlightsAccess) reloadHighlights(chapter)
                }
            }
            combine(configState, noteChangeCount) { config, changeCount ->
                NotesRequest(currentSessionId(), config.hasReadAccess, changeCount)
            }.distinctUntilChanged()
                .collectLatest { request ->
                    if (!request.hasReadAccess) {
                        lastLoaded = null
                        current = null
                        send(null)
                        return@collectLatest
                    }
                    try {
                        hasValidToken()
                        val loaded =
                            LoadedChapterNotes(
                                chapter,
                                request.sessionId,
                                notesApi.chapterNotes(chapter),
                                request.changeCount,
                            )
                        lastLoaded = loaded
                        current = loaded
                        send(loaded)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.w("Failed to load notes for $chapter", e)
                        val reason = (e as? YouVersionNetworkException)?.reason
                        if (reason == YouVersionNetworkException.Reason.NOT_PERMITTED ||
                            reason == YouVersionNetworkException.Reason.MISSING_AUTHENTICATION
                        ) {
                            lastLoaded = null
                            val refused =
                                LoadedChapterNotes(
                                    chapter,
                                    request.sessionId,
                                    emptyList(),
                                    request.changeCount,
                                    hasLoadFailed = true,
                                )
                            current = refused
                            send(refused)
                        } else {
                            current =
                                current?.let {
                                    LoadedChapterNotes(
                                        it.chapter,
                                        it.sessionId,
                                        it.notes,
                                        request.changeCount,
                                        hasLoadFailed = true,
                                    )
                                }
                            current?.let { send(it) }
                        }
                    }
                }
        }.onStart { emit(lastLoaded?.takeIf { it.chapter == chapter }) }

    private data class NotesRequest(
        val sessionId: String?,
        val hasReadAccess: Boolean,
        val changeCount: Int,
    )

    private class LoadedChapterNotes(
        val chapter: BibleReference,
        val sessionId: String?,
        val notes: List<Note>,
        val changeCount: Int,
        val hasLoadFailed: Boolean = false,
    )
}

private val Config?.hasReadAccess: Boolean
    get() = this != null && isSignedIn && YouVersionPermissions.READ_NOTES in grantedPermissionValues

private val Config?.hasHighlightsAccess: Boolean
    get() = this != null && isSignedIn && YouVersionPermissions.HIGHLIGHTS in grantedPermissionValues

/**
 * Every page of the notes attached to [chapter] in its Bible version, each note once, keeping only those whose
 * attachment is in [chapter]. Throws when the server repeats a page token rather than looping on it.
 */
internal suspend fun NotesApi.chapterNotes(chapter: BibleReference): List<Note> {
    val notes = mutableListOf<Note>()
    val seenPageTokens = mutableSetOf<String>()
    var pageToken: String? = null
    do {
        val page = notes(references = listOf(chapter), pageSize = NOTES_PAGE_SIZE, pageToken = pageToken)
        notes += page.data
        pageToken = page.nextPageToken
        check(pageToken == null || seenPageTokens.add(pageToken)) { "The server repeated a notes page token" }
    } while (pageToken != null)
    return notes.distinctBy { it.id }.filter { note -> note.references.orEmpty().any { it.overlaps(chapter) } }
}
