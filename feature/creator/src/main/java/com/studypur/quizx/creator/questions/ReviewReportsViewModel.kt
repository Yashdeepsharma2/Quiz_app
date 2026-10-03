package com.studypur.quizx.creator.questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.reports.ReportReplyRepository
import com.studypur.quizx.data.reports.ReportedQuestionRepository
import com.studypur.quizx.data.test.QuestionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewReportsUiState(
    val isLoading: Boolean = true,
    val reports: List<ReportedQuestion> = emptyList(),
    val questionsById: Map<String, Question> = emptyMap(),
    val error: Throwable? = null,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false,
    val threadReportId: String? = null,
    val threadReplies: List<ReportReply> = emptyList(),
    val isThreadLoading: Boolean = false,
    val isSendingReply: Boolean = false,
    val threadError: String? = null
)

@HiltViewModel
class ReviewReportsViewModel @Inject constructor(
    private val repo: ReportedQuestionRepository,
    private val questions: QuestionRepository,
    private val replies: ReportReplyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewReportsUiState())
    val state: StateFlow<ReviewReportsUiState> = _state.asStateFlow()
    private var threadJob: Job? = null
    private var reviewerId: String = ""
    private var isOwnerReviewer: Boolean = false

    fun load(reviewerId: String, isOwner: Boolean) {
        if (reviewerId.isBlank()) return
        this.reviewerId = reviewerId
        this.isOwnerReviewer = isOwner
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, endReached = false) }
            try {
                val rows = repo.getPendingReports(reviewerId, isOwnerReviewer)
                val questionsById = runCatching {
                    questions.getQuestionsByIds(rows.map { it.questionId }.distinct())
                        .associateBy { it.questionId }
                }.getOrDefault(emptyMap())
                _state.update {
                    it.copy(
                        isLoading = false,
                        reports = rows,
                        questionsById = questionsById,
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
                val older = repo.loadOlderPendingReports(cursor, reviewerId, isOwnerReviewer)
                val questionsById = runCatching {
                    questions.getQuestionsByIds(older.map { it.questionId }.distinct())
                        .associateBy { it.questionId }
                }.getOrDefault(emptyMap())
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        reports = it.reports + older,
                        questionsById = it.questionsById + questionsById,
                        endReached = older.size < ReportedQuestionRepository.DEFAULT_PAGE_SIZE
                    )
                }
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "loadMore failed", e)
                _state.update { it.copy(isLoadingMore = false, error = e) }
            }
        }
    }

    /** Keeps re-evaluating reports in the active queue; closed reports leave it. */
    fun setStatus(reportId: String, newStatus: String) {
        val before = _state.value.reports
        _state.update { state ->
            val next = if (newStatus in setOf("PENDING", "RE_EVALUATING")) {
                state.reports.map { report ->
                    if (report.reportId == reportId) report.copy(status = newStatus) else report
                }
            } else {
                state.reports.filterNot { it.reportId == reportId }
            }
            state.copy(reports = next)
        }
        viewModelScope.launch {
            try {
                repo.setStatus(reportId, newStatus)
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "setStatus failed", e)
                _state.update { it.copy(reports = before, error = e) }
            }
        }
    }

    fun requestReevaluation(reportId: String) = setStatus(reportId, "RE_EVALUATING")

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
                replies.observeReplies(ReportType.QUESTION, reportId).collect { rows ->
                    _state.update {
                        it.copy(threadReplies = rows, isThreadLoading = false, threadError = null)
                    }
                }
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "observeThread failed", e)
                _state.update { it.copy(isThreadLoading = false, threadError = e.message) }
            }
        }
    }

    fun sendReply(reportId: String, message: String) {
        if (message.isBlank() || _state.value.isSendingReply) return
        _state.update { it.copy(isSendingReply = true, threadError = null) }
        viewModelScope.launch {
            try {
                replies.sendReply(ReportType.QUESTION, reportId, message)
                _state.update { it.copy(isSendingReply = false) }
            } catch (e: Exception) {
                Logger.e("ReviewReportsVM", "sendReply failed", e)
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
