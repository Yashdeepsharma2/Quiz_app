package com.studypur.quizx.creator.questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.discussion.DiscussionRepository
import com.studypur.quizx.data.reports.ReportedCommentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewCommentReportsUiState(
    val isLoading: Boolean = false,
    val reports: List<ReportedComment> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class ReviewCommentReportsViewModel @Inject constructor(
    private val repository: ReportedCommentRepository,
    private val discussionRepository: DiscussionRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewCommentReportsUiState())
    val state: StateFlow<ReviewCommentReportsUiState> = _state.asStateFlow()

    init {
        loadReports()
    }

    private fun loadReports() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.getPendingReports()
                _state.update { it.copy(isLoading = false, reports = list) }
            } catch (e: Exception) {
                Logger.e("ReviewCommentReportsVM", "loadReports failed", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun updateReportStatus(reportId: String, newStatus: String, commentId: String? = null) {
        viewModelScope.launch {
            try {
                repository.setStatus(reportId, newStatus)

                // If resolving, delete the comment
                if (newStatus == "RESOLVED" && commentId != null) {
                    try {
                        discussionRepository.deleteComment(commentId)
                    } catch (e: Exception) {
                        Logger.e("ReviewCommentReportsVM", "Failed to delete resolved comment", e)
                    }
                }

                // Filter out locally for immediate update
                _state.update { curr ->
                    curr.copy(reports = curr.reports.filter { it.reportId != reportId })
                }
            } catch (e: Exception) {
                Logger.e("ReviewCommentReportsVM", "updateReportStatus failed", e)
                _state.update { it.copy(error = e.message) }
            }
        }
    }
}
