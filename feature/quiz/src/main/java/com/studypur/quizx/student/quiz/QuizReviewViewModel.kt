package com.studypur.quizx.student.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Analytics
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.data.bookmarks.BookmarkRepository
import com.studypur.quizx.data.reports.ReportedQuestionRepository
import com.studypur.quizx.data.test.QuestionRepository
import com.studypur.quizx.data.test.TestRepository
import com.studypur.quizx.result.ReviewEntry
import com.studypur.quizx.result.view.GetResult
import com.studypur.quizx.student.bookmarks.Bookmark
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One row in the review screen — pairs the question with the server-issued
 * review entry (correctAnswer + explanation are server-authored, never
 * read from `questionsPrivate` by the client).
 */
data class ReviewRow(
    val question: Question,
    val review: ReviewEntry
)

data class QuizReviewUiState(
    val isLoading: Boolean = true,
    val rows: List<ReviewRow> = emptyList(),
    val testTitle: String = "",
    val bookmarkedQuestionIds: Set<String> = emptySet(),
    val revisionQuestionIds: Set<String> = emptySet(),
    val error: Throwable? = null
)

@HiltViewModel
class QuizReviewViewModel @Inject constructor(
    private val questions: QuestionRepository,
    private val tests: TestRepository,
    private val bookmarks: BookmarkRepository,
    private val reports: ReportedQuestionRepository
) : ViewModel() {

    private val _state = MutableStateFlow(QuizReviewUiState())
    val state: StateFlow<QuizReviewUiState> = _state.asStateFlow()

    fun load(attemptId: String, currentUserId: String?) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val result = GetResult.getResult(attemptId)
                if (result == null || result.review.isEmpty()) {
                    _state.update { it.copy(isLoading = false, rows = emptyList()) }
                    return@launch
                }

                val qList = questions.getQuestionsForTest(result.testId)
                val byId = qList.associateBy { it.questionId }
                val rows = result.review.mapNotNull { entry ->
                    byId[entry.questionId]?.let { ReviewRow(it, entry) }
                }

                val title = runCatching { tests.getTest(result.testId)?.title.orEmpty() }
                    .getOrDefault("")

                val bookmarked = if (currentUserId != null) {
                    runCatching {
                        bookmarks.getBookmarkedQuestionIds(currentUserId, rows.map { it.question.questionId })
                    }.getOrDefault(emptySet())
                } else emptySet()
                val revision = if (currentUserId != null) {
                    runCatching {
                        bookmarks.getRevisionQuestionIds(currentUserId, rows.map { it.question.questionId })
                    }.getOrDefault(emptySet())
                } else emptySet()

                _state.update {
                    it.copy(
                        isLoading = false,
                        rows = rows,
                        testTitle = title,
                        bookmarkedQuestionIds = bookmarked,
                        revisionQuestionIds = revision
                    )
                }
            } catch (e: Exception) {
                Logger.e("QuizReviewVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    /**
     * Toggles the bookmark for [row]. Updates the local set optimistically
     * and rolls back on failure.
     */
    fun toggleBookmark(userId: String, row: ReviewRow, onError: (Throwable) -> Unit) {
        val qId = row.question.questionId
        val isBookmarked = _state.value.bookmarkedQuestionIds.contains(qId)
        // Optimistic UI update.
        _state.update { s ->
            val next = if (isBookmarked) s.bookmarkedQuestionIds - qId
                       else s.bookmarkedQuestionIds + qId
            s.copy(bookmarkedQuestionIds = next)
        }
        viewModelScope.launch {
            try {
                if (isBookmarked) {
                    bookmarks.remove(userId, qId)
                    Analytics.bookmarkRemoved(qId)
                } else {
                    bookmarks.add(
                        Bookmark(
                            userId = userId,
                            questionId = qId,
                            testId = row.question.testId,
                            testTitle = _state.value.testTitle,
                            questionText = row.question.questionText,
                            optionA = row.question.optionA,
                            optionB = row.question.optionB,
                            optionC = row.question.optionC,
                            optionD = row.question.optionD,
                            correctAnswer = row.review.correctAnswer,
                            explanation = row.review.explanation,
                            outcome = row.review.outcome
                            // bookmarkId + createdAt assigned by repository.
                        )
                    )
                    Analytics.bookmarkAdded(qId)
                }
            } catch (e: Exception) {
                Logger.e("QuizReviewVM", "toggleBookmark failed", e)
                // Roll back the optimistic update so the icon reflects truth.
                _state.update { s ->
                    val rolled = if (isBookmarked) s.bookmarkedQuestionIds + qId
                                 else s.bookmarkedQuestionIds - qId
                    s.copy(bookmarkedQuestionIds = rolled)
                }
                onError(e)
            }
        }
    }

    fun toggleRevision(userId: String, row: ReviewRow, onError: (Throwable) -> Unit) {
        val qId = row.question.questionId
        val isInRevision = _state.value.revisionQuestionIds.contains(qId)
        _state.update { s ->
            val nextRevision = if (isInRevision) s.revisionQuestionIds - qId
                               else s.revisionQuestionIds + qId
            val nextBookmarks = if (isInRevision) s.bookmarkedQuestionIds
                                else s.bookmarkedQuestionIds + qId
            s.copy(
                revisionQuestionIds = nextRevision,
                bookmarkedQuestionIds = nextBookmarks
            )
        }
        viewModelScope.launch {
            try {
                bookmarks.setQuestionRevision(
                    Bookmark(
                        userId = userId,
                        questionId = qId,
                        testId = row.question.testId,
                        testTitle = _state.value.testTitle,
                        questionText = row.question.questionText,
                        optionA = row.question.optionA,
                        optionB = row.question.optionB,
                        optionC = row.question.optionC,
                        optionD = row.question.optionD,
                        correctAnswer = row.review.correctAnswer,
                        explanation = row.review.explanation,
                        outcome = row.review.outcome,
                        inRevisionSet = !isInRevision
                    ),
                    inRevisionSet = !isInRevision
                )
            } catch (e: Exception) {
                Logger.e("QuizReviewVM", "toggleRevision failed", e)
                _state.update { s ->
                    val rolledRevision = if (isInRevision) s.revisionQuestionIds + qId
                                         else s.revisionQuestionIds - qId
                    s.copy(revisionQuestionIds = rolledRevision)
                }
                onError(e)
            }
        }
    }

    fun submitReport(
        question: Question,
        reporterId: String,
        reason: String,
        onSuccess: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                reports.reportQuestion(
                    reporterId = reporterId,
                    questionId = question.questionId,
                    testId = question.testId,
                    reason = reason
                )
                onSuccess()
            } catch (e: Exception) {
                Logger.e("QuizReviewVM", "submitReport failed", e)
                onError(e)
            }
        }
    }
}
