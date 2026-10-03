package com.studypur.quizx.creator.questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.discussion.DiscussionRepository
import com.studypur.quizx.data.reports.ReportReplyRepository
import com.studypur.quizx.data.reports.ReportedCommentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewCommentReportsUiState(
    val isLoading: Boolean = false,
    val reports: List<ReportedComment> = emptyList(),
    val commentTextById: Map<String, String> = emptyMap(),
    val error: String? = null,
    val threadReportId: String? = null,
    val threadReplies: List<ReportReply> = emptyList(),
    val isThreadLoading: Boolean = false,
    val isSendingReply: Boolean = false,
    val threadError: String? = null
)

@HiltViewModel
class ReviewCommentReportsViewModel @Inject constructor(
    private val repository: ReportedCommentRepository,
    private val discussionRepository: DiscussionRepository,
    private val replyRepository: ReportReplyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewCommentReportsUiState())
    val state: StateFlow<ReviewCommentReportsUiState> = _state.asStateFlow()
    private var threadJob: Job? = null

    fun loadReports(reviewerId: String, isOwner: Boolean) {
        if (reviewerId.isBlank()) return
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.getPendingReports(reviewerId, isOwner)
                val commentText = runCatching {
                    discussionRepository.getCommentsByIds(list.map { it.commentId }.distinct())
                        .associate { it.commentId to it.text }
                }.getOrDefault(emptyMap())
                _state.update { it.copy(isLoading = false, reports = list, commentTextById = commentText) }
            } catch (e: Exception) {
                Logger.e("ReviewCommentReportsVM", "loadReports failed", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun updateReportStatus(reportId: String, newStatus: String) {
        val before = _state.value.reports
        _state.update { current -> current.copy(reports = current.reports.filterNot { it.reportId == reportId }) }
        viewModelScope.launch {
            try {
                // For COMMENT reports, the callable updates the report and
                // deletes the offending discussion comment in the same transaction.
                repository.setStatus(reportId, newStatus)
            } catch (e: Exception) {
                Logger.e("ReviewCommentReportsVM", "updateReportStatus failed", e)
                _state.update { it.copy(reports = before, error = e.message) }
            }
        }
    }

    fun observeThread(reportId: String) {
        if (_state.value.threadReportId == reportId && threadJob?.isActive == true) return
        threadJob?.cancel()
        _state.update {
            it.copy(
                threadReportId = reportId,
                threadReplies = emptyList(),
                isThreadLoading = true,
                isSendingReply = false,
                threadError = null
            )
        }
        threadJob = viewModelScope.launch {
            try {
                replyRepository.observeReplies(ReportType.COMMENT, reportId).collect { rows ->
                    _state.update { it.copy(threadReplies = rows, isThreadLoading = false, threadError = null) }
                }
            } catch (e: Exception) {
                Logger.e("ReviewCommentReportsVM", "observeThread failed", e)
                _state.update { it.copy(isThreadLoading = false, threadError = e.message) }
            }
        }
    }

    fun sendReply(reportId: String, message: String) {
        if (message.isBlank() || _state.value.isSendingReply) return
        _state.update { it.copy(isSendingReply = true, threadError = null) }
        viewModelScope.launch {
            try {
                replyRepository.sendReply(ReportType.COMMENT, reportId, message)
                _state.update { it.copy(isSendingReply = false) }
            } catch (e: Exception) {
                Logger.e("ReviewCommentReportsVM", "sendReply failed", e)
                _state.update { it.copy(isSendingReply = false, threadError = e.message ?: "Reply could not be sent.") }
            }
        }
    }

    fun clearThread() {
        threadJob?.cancel()
        threadJob = null
        _state.update {
            it.copy(
                threadReportId = null,
                threadReplies = emptyList(),
                isThreadLoading = false,
                isSendingReply = false,
                threadError = null
            )
        }
    }
}
