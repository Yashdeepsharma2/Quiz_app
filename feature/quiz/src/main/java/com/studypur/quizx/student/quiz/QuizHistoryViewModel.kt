package com.studypur.quizx.student.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.results.ResultRepository
import com.studypur.quizx.result.ResultModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuizHistoryUiState(
    val isLoading: Boolean = true,
    val results: List<ResultModel> = emptyList(),
    val error: Throwable? = null,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false
)

@HiltViewModel
class QuizHistoryViewModel @Inject constructor(
    private val repo: ResultRepository
) : ViewModel() {

    private val _state = MutableStateFlow(QuizHistoryUiState())
    val state: StateFlow<QuizHistoryUiState> = _state.asStateFlow()

    private var loadedUserId: String = ""

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        loadedUserId = userId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, endReached = false) }
            try {
                val rows = repo.getResultsForUser(userId)
                _state.update {
                    it.copy(
                        isLoading = false,
                        results = rows,
                        endReached = rows.size < ResultRepository.DEFAULT_PAGE_SIZE
                    )
                }
            } catch (e: Exception) {
                Logger.e("QuizHistoryVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun loadMore() {
        val userId = loadedUserId
        val current = _state.value
        if (userId.isBlank() || current.isLoadingMore || current.endReached) return
        val cursor = current.results.lastOrNull()?.resultId ?: return
        _state.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val older = repo.loadOlderResultsForUser(userId, cursor)
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        results = it.results + older,
                        endReached = older.size < ResultRepository.DEFAULT_PAGE_SIZE
                    )
                }
            } catch (e: Exception) {
                Logger.e("QuizHistoryVM", "loadMore failed", e)
                _state.update { it.copy(isLoadingMore = false, error = e) }
            }
        }
    }
}
