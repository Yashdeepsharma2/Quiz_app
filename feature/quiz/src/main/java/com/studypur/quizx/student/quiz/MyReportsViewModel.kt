package com.studypur.quizx.student.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.questions.ReportReply
import com.studypur.quizx.creator.questions.ReportType
import com.studypur.quizx.data.reports.ReportReplyRepository
import com.studypur.quizx.data.reports.ReportedCommentRepository
import com.studypur.quizx.data.reports.ReportedQuestionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A unified student-facing row from either report collection. */
data class MyReportItem(
    val reportId: String,
    val type: ReportType,
    val questionId: String,
    val relatedId: String,
    val reason: String,
    val status: String,
    val timestamp: Long,
    val statusUpdatedAtMillis: Long? = null
)

data class MyReportsUiState(
    val isLoading: Boolean = false,
    val reports: List<MyReportItem> = emptyList(),
    val error: String? = null,
    val threadReport: MyReportItem? = null,
    val threadReplies: List<ReportReply> = emptyList(),
    val isThreadLoading: Boolean = false,
    val isSendingReply: Boolean = false,
    val threadError: String? = null
)

@HiltViewModel
class MyReportsViewModel @Inject constructor(
    private val questionReports: ReportedQuestionRepository,
    private val commentReports: ReportedCommentRepository,
    private val replyRepository: ReportReplyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MyReportsUiState())
    val state: StateFlow<MyReportsUiState> = _state.asStateFlow()
    private var threadJob: Job? = null

    fun load(userId: String) {
        if (userId.isBlank()) return
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val reports = coroutineScope {
                    val questionRows = async { questionReports.getReportsByUser(userId) }
                    val commentRows = async { commentReports.getReportsByUser(userId) }
                    val questions = questionRows.await().map { report ->
                        MyReportItem(
                            reportId = report.reportId,
                            type = ReportType.QUESTION,
                            questionId = report.questionId,
                            relatedId = report.questionId,
                            reason = report.reason,
                            status = report.status,
                            timestamp = report.timestamp,
                            statusUpdatedAtMillis = report.statusUpdatedAt?.time
                        )
                    }
                    val comments = commentRows.await().map { report ->
                        MyReportItem(
                            reportId = report.reportId,
                            type = ReportType.COMMENT,
                            questionId = report.questionId,
                            relatedId = report.commentId,
                            reason = report.reason,
                            status = report.status,
                            timestamp = report.timestamp,
                            statusUpdatedAtMillis = report.statusUpdatedAt?.time
                        )
                    }
                    questions + comments
                }.sortedByDescending { it.timestamp }
                _state.update { it.copy(isLoading = false, reports = reports, error = null) }
            } catch (e: Exception) {
                Logger.e("MyReportsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e.message ?: "Reports could not be loaded.") }
            }
        }
    }

    fun observeThread(report: MyReportItem) {
        if (_state.value.threadReport?.reportId == report.reportId && threadJob?.isActive == true) return
        threadJob?.cancel()
        _state.update {
            it.copy(
                threadReport = report,
                threadReplies = emptyList(),
                isThreadLoading = true,
                isSendingReply = false,
                threadError = null
            )
        }
        threadJob = viewModelScope.launch {
            try {
                replyRepository.observeReplies(report.type, report.reportId).collect { rows ->
                    _state.update { it.copy(threadReplies = rows, isThreadLoading = false, threadError = null) }
                }
            } catch (e: Exception) {
                Logger.e("MyReportsVM", "observeThread failed", e)
                _state.update { it.copy(isThreadLoading = false, threadError = e.message) }
            }
        }
    }

    fun sendReply(report: MyReportItem, message: String) {
        if (message.isBlank() || _state.value.isSendingReply) return
        _state.update { it.copy(isSendingReply = true, threadError = null) }
        viewModelScope.launch {
            try {
                val reopened = replyRepository.sendReply(report.type, report.reportId, message)
                _state.update { current ->
                    val updatedReports = if (reopened) {
                        current.reports.map { item ->
                            if (item.reportId == report.reportId) item.copy(
                                status = "PENDING",
                                statusUpdatedAtMillis = System.currentTimeMillis()
                            ) else item
                        }
                    } else current.reports
                    val threadReport = current.threadReport?.let { selected ->
                        if (reopened && selected.reportId == report.reportId) {
                            selected.copy(
                                status = "PENDING",
                                statusUpdatedAtMillis = System.currentTimeMillis()
                            )
                        } else selected
                    }
                    current.copy(
                        isSendingReply = false,
                        reports = updatedReports,
                        threadReport = threadReport
                    )
                }
            } catch (e: Exception) {
                Logger.e("MyReportsVM", "sendReply failed", e)
                _state.update { it.copy(isSendingReply = false, threadError = e.message ?: "Reply could not be sent.") }
            }
        }
    }

    fun clearThread() {
        threadJob?.cancel()
        threadJob = null
        _state.update {
            it.copy(
                threadReport = null,
                threadReplies = emptyList(),
                isThreadLoading = false,
                isSendingReply = false,
                threadError = null
            )
        }
    }
}
