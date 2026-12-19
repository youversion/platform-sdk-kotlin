package com.youversion.platform.reader.screens.references

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.InitializerViewModelFactoryBuilder
import androidx.lifecycle.viewmodel.initializer
import com.youversion.platform.core.bibles.domain.BibleReference
import com.youversion.platform.core.bibles.models.BibleVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class ReferencesViewModel(
    private val bibleVersion: BibleVersion,
    bibleReference: BibleReference,
) : ViewModel() {
    private val _state: MutableStateFlow<State>
    val state: StateFlow<State> by lazy { _state.asStateFlow() }

    init {
        val rows =
            bibleVersion.bookCodes
                ?.map { bookUsfm ->
                    ReferenceRow(
                        bookCode = bookUsfm,
                        bookName = bibleVersion.bookName(bookUsfm),
                        chapters = bibleVersion.chapterLabels(bookUsfm),
                        introPassageId = bibleVersion.book(bookUsfm)?.intro?.passageId,
                    )
                } ?: emptyList()

        val initialState =
            State(
                referenceRows = rows,
                expandedBookCode = bibleReference.bookUSFM,
            )
        _state = MutableStateFlow(initialState)
    }

    fun onAction(action: Action) {
        when (action) {
            is Action.ToggleBook -> {
                val expanded = if (_state.value.expandedBookCode == action.bookCode) null else action.bookCode
                _state.update { it.copy(expandedBookCode = expanded) }
            }

            is Action.SetSearchQuery -> {
                _state.update { it.copy(searchQuery = action.query) }
            }
        }
    }

    // ----- State
    data class State(
        val referenceRows: List<ReferenceRow>,
        val expandedBookCode: String?,
        val searchQuery: String = "",
    ) {
        val isSearchActive: Boolean
            get() = searchQuery.isNotBlank()

        /**
         * The position in [referenceRows] of the expanded book, or `null` when no book is expanded or the expanded
         * book is not listed.
         */
        val expandedBookIndex: Int?
            get() = referenceRows.indexOfFirst { it.bookCode == expandedBookCode }.takeIf { it >= 0 }

        val filteredReferenceRows: List<ReferenceRow>
            get() =
                if (searchQuery.isBlank()) {
                    referenceRows
                } else {
                    referenceRows.filter {
                        it.bookName?.contains(searchQuery, ignoreCase = true) == true
                    }
                }
    }

    sealed interface Action {
        /** Expand the book with [bookCode] to show its chapters, or collapse it when it is already expanded. */
        data class ToggleBook(
            val bookCode: String,
        ) : Action

        /** Show only the books whose names contain [query]. */
        data class SetSearchQuery(
            val query: String,
        ) : Action
    }

    // ----- Injection
    companion object {
        fun factory(
            bibleVersion: BibleVersion,
            bibleReference: BibleReference,
        ): ViewModelProvider.Factory =
            InitializerViewModelFactoryBuilder()
                .apply {
                    initializer {
                        ReferencesViewModel(
                            bibleVersion = bibleVersion,
                            bibleReference = bibleReference,
                        )
                    }
                }.build()
    }
}
