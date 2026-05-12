package com.studypur.quizx.creator.questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.test.QuestionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ManageQuestionsUiState(
    val isLoading: Boolean = true,
    val questions: List<Question> = emptyList(),
    val error: Throwable? = null,
    val workingOn: String? = null
)

@HiltViewModel
class ManageQuestionsViewModel @Inject constructor(
    private val questions: QuestionRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageQuestionsUiState())
    val state: StateFlow<ManageQuestionsUiState> = _state.asStateFlow()

    fun load(testId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = questions.getQuestionsForTest(testId)
                _state.update { it.copy(isLoading = false, questions = rows) }
            } catch (e: Exception) {
                Logger.e("ManageQuestionsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun delete(questionId: String, onError: (Throwable) -> Unit = {}) {
        if (_state.value.workingOn != null) return
        _state.update { it.copy(workingOn = questionId) }
        viewModelScope.launch {
            try {
                // Repository's delete() is atomic — public + private docs in
                // a single Firestore batch. Optimistically remove from the
                // local list once the write returns.
                questions.deleteQuestion(questionId)
                _state.update { s ->
                    s.copy(questions = s.questions.filter { it.questionId != questionId })
                }
            } catch (e: Exception) {
                Logger.e("ManageQuestionsVM", "delete failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }
}
