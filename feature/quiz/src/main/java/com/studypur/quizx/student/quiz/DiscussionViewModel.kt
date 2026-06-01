package com.studypur.quizx.student.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.discussion.DiscussionRepository
import com.studypur.quizx.data.reports.ReportedCommentRepository
import com.studypur.quizx.student.discussion.DiscussionComment
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscussionUiState(
    val isLoading: Boolean = false,
    val comments: List<DiscussionComment> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class DiscussionViewModel @Inject constructor(
    private val repository: DiscussionRepository,
    private val reportedCommentRepository: ReportedCommentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(DiscussionUiState())
    val state: StateFlow<DiscussionUiState> = _state.asStateFlow()

    private var currentQuestionId: String? = null

    fun loadComments(questionId: String) {
        currentQuestionId = questionId
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.getComments(questionId)
                _state.update { it.copy(isLoading = false, comments = list) }
            } catch (e: Exception) {
                Logger.e("DiscussionVM", "loadComments failed", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun postComment(questionId: String, userId: String, userName: String, text: String, replyToId: String?) {
        viewModelScope.launch {
            try {
                val comment = DiscussionComment(
                    questionId = questionId,
                    userId = userId,
                    userName = userName,
                    text = text,
                    replyToCommentId = replyToId
                )
                repository.postComment(comment)
                loadComments(questionId) // Refresh list
            } catch (e: Exception) {
                Logger.e("DiscussionVM", "postComment failed", e)
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun deleteComment(commentId: String) {
        viewModelScope.launch {
            try {
                repository.deleteComment(commentId)
                currentQuestionId?.let { loadComments(it) }
            } catch (e: Exception) {
                Logger.e("DiscussionVM", "deleteComment failed", e)
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun toggleLike(commentId: String, userId: String) {
        viewModelScope.launch {
            try {
                repository.toggleLike(commentId, userId)
                currentQuestionId?.let { loadComments(it) }
            } catch (e: Exception) {
                Logger.e("DiscussionVM", "toggleLike failed", e)
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun reportComment(commentId: String, userId: String, questionId: String, reason: String) {
        viewModelScope.launch {
            try {
                reportedCommentRepository.reportComment(
                    reporterId = userId,
                    commentId = commentId,
                    questionId = questionId,
                    reason = reason
                )
            } catch (e: Exception) {
                Logger.e("DiscussionVM", "reportComment failed", e)
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }
}
