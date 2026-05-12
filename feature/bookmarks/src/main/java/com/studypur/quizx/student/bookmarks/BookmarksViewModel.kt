package com.studypur.quizx.student.bookmarks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.bookmarks.BookmarkRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BookmarksUiState(
    val isLoading: Boolean = true,
    val items: List<Bookmark> = emptyList(),
    val filter: BookmarkFilter = BookmarkFilter.ALL,
    val query: String = "",
    val error: Throwable? = null,
    /**
     * Live snapshot from `observeMine` covers the [DEFAULT_PAGE_SIZE] most
     * recent bookmarks. Older bookmarks load on demand via [loadMore] and
     * append to [items]; once a load returns an empty list we set
     * [endReached] so the UI can hide the button.
     */
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false
)

enum class BookmarkFilter { ALL, QUESTIONS, QUIZZES, BATCHES, REVISION }

@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val repo: BookmarkRepository
) : ViewModel() {

    private val _state = MutableStateFlow(BookmarksUiState())
    val state: StateFlow<BookmarksUiState> = _state.asStateFlow()

    private var boundUserId: String = ""
    private var livePageSize: Int = 0

    fun bind(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false, items = emptyList()) }
            return
        }
        boundUserId = userId
        viewModelScope.launch {
            try {
                repo.observeMine(userId).collect { rows ->
                    livePageSize = rows.size
                    _state.update { current ->
                        // The live snapshot replaces ONLY the page-1 portion
                        // of the list. Older bookmarks loaded by loadMore()
                        // stay appended after the live page so the user
                        // doesn't lose scroll position when a new bookmark
                        // appears at the top.
                        val olderTail = current.items.drop(livePageSize)
                        current.copy(
                            isLoading = false,
                            items = rows + olderTail
                        )
                    }
                }
            } catch (e: Exception) {
                Logger.e("BookmarksVM", "observe failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun loadMore() {
        val userId = boundUserId
        val current = _state.value
        if (userId.isBlank() || current.isLoadingMore || current.endReached) return
        val cursor = current.items.lastOrNull()?.bookmarkId ?: return
        _state.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val older = repo.loadOlder(userId, cursor)
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        items = it.items + older,
                        endReached = older.isEmpty()
                    )
                }
            } catch (e: Exception) {
                Logger.e("BookmarksVM", "loadMore failed", e)
                _state.update { it.copy(isLoadingMore = false, error = e) }
            }
        }
    }

    fun remove(bookmark: Bookmark) {
        viewModelScope.launch {
            runCatching {
                repo.removeItem(bookmark.userId, bookmark.typeEnum, bookmark.effectiveItemId)
            }
                .onFailure { Logger.e("BookmarksVM", "remove failed", it) }
        }
    }

    fun setFilter(filter: BookmarkFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
    }
}
