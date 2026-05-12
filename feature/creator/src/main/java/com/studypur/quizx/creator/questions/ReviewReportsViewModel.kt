package com.studypur.quizx.creator.questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.reports.ReportedQuestionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewReportsUiState(
    val isLoading: Boolean = true,
    val reports: List<ReportedQuestion> = emptyList(),
    val error: Throwable? = null,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false
)

@HiltViewModel
class ReviewReportsViewModel @Inject constructor(
    private val repo: ReportedQuestionRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewReportsUiState())
    val state: StateFlow<ReviewReportsUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update {
                it.copy(isLoading = true, error = null, endReached = false)
            }
            try {
                val rows = repo.getPendingReports()
                _state.update {
                    it.copy(
                        isLoading = false,
                        reports = rows,
                        endReached = rows.size < ReportedQuestionRepository.DEFAULT_PAGE_SIZE
                    )
                }
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (current.isLoadingMore || current.endReached) return
        val cursor = current.reports.lastOrNull()?.reportId ?: return
        _state.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val older = repo.loadOlderPendingReports(cursor)
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        reports = it.reports + older,
                        endReached = older.size < ReportedQuestionRepository.DEFAULT_PAGE_SIZE
                    )
                }
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "loadMore failed", e)
                _state.update { it.copy(isLoadingMore = false, error = e) }
            }
        }
    }

    /**
     * Updates a report's status and removes it from the local pending list
     * (since pending-only is what this screen shows). On failure we re-add
     * the row so the moderator notices the action didn't take.
     */
    fun setStatus(reportId: String, newStatus: String) {
        val before = _state.value.reports
        _state.update { s -> s.copy(reports = s.reports.filter { it.reportId != reportId }) }
        viewModelScope.launch {
            try {
                repo.setStatus(reportId, newStatus)
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "setStatus failed", e)
                _state.update { it.copy(reports = before, error = e) }
            }
        }
    }

    fun requestReevaluation(reportId: String) {
        val before = _state.value.reports
        _state.update { s -> s.copy(reports = s.reports.filter { it.reportId != reportId }) }
        viewModelScope.launch {
            try {
                repo.requestReevaluation(reportId)
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "requestReevaluation failed", e)
                _state.update { it.copy(reports = before, error = e) }
            }
        }
    }
}
