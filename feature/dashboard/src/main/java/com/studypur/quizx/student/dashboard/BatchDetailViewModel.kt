package com.studypur.quizx.student.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Analytics
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.bookmarks.BookmarkRepository
import com.studypur.quizx.student.bookmarks.Bookmark
import com.studypur.quizx.student.bookmarks.BookmarkType
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BatchDetailUiState(
    val isLoading: Boolean = true,
    val batch: Batch? = null,
    val isBookmarked: Boolean = false,
    val error: Throwable? = null
)

@HiltViewModel
class BatchDetailViewModel @Inject constructor(
    private val repo: BatchRepository,
    private val bookmarks: BookmarkRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(BatchDetailUiState())
    val state: StateFlow<BatchDetailUiState> = _state.asStateFlow()

    fun load(batchId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val batch = repo.getBatch(batchId)
                val userId = GetSession.getUserId(appContext)
                val isBookmarked = if (batch != null && userId != null) {
                    runCatching {
                        bookmarks.isItemBookmarked(userId, BookmarkType.BATCH, batch.batchId)
                    }.getOrDefault(false)
                } else false
                _state.update { it.copy(isLoading = false, batch = batch, isBookmarked = isBookmarked) }
                if (batch != null) Analytics.batchView(batchId)
            } catch (e: Exception) {
                Logger.e("BatchDetailVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun toggleBookmark() {
        val batch = _state.value.batch ?: return
        val userId = GetSession.getUserId(appContext) ?: return
        val isBookmarked = _state.value.isBookmarked
        _state.update { it.copy(isBookmarked = !isBookmarked) }
        viewModelScope.launch {
            try {
                if (isBookmarked) {
                    bookmarks.removeItem(userId, BookmarkType.BATCH, batch.batchId)
                } else {
                    bookmarks.add(
                        Bookmark(
                            userId = userId,
                            bookmarkType = BookmarkType.BATCH.name,
                            itemId = batch.batchId,
                            batchId = batch.batchId,
                            batchTitle = batch.title,
                            title = batch.title
                        )
                    )
                }
            } catch (e: Exception) {
                Logger.e("BatchDetailVM", "toggleBookmark failed", e)
                _state.update { it.copy(isBookmarked = isBookmarked) }
            }
        }
    }
}
