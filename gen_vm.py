new_content = """package com.studypur.quizx.creator.questions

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
    val workingOn: String? = null,
    val selectedSection: String? = null,
    val selectedType: String? = null,
    val selectedQuestionIds: Set<String> = emptySet(),
    val privateQuestions: Map<String, com.studypur.quizx.creator.questions.QuestionPrivate> = emptyMap()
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
                val privateRows = questions.getPrivateQuestionsForTest(testId)
                val privateMap = privateRows.associateBy { it.questionId }
                _state.update { it.copy(isLoading = false, questions = rows.sortedBy { q -> q.orderIndex }, privateQuestions = privateMap) }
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

    fun setSectionFilter(section: String?) {
        _state.update { it.copy(selectedSection = section) }
    }

    fun setTypeFilter(type: String?) {
        _state.update { it.copy(selectedType = type) }
    }

    fun toggleSelection(questionId: String) {
        _state.update { s ->
            val newSelection = if (s.selectedQuestionIds.contains(questionId)) {
                s.selectedQuestionIds - questionId
            } else {
                s.selectedQuestionIds + questionId
            }
            s.copy(selectedQuestionIds = newSelection)
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedQuestionIds = emptySet()) }
    }

    fun bulkDelete(onComplete: () -> Unit, onError: (Throwable) -> Unit) {
        val ids = _state.value.selectedQuestionIds.toList()
        if (ids.isEmpty()) return

        _state.update { it.copy(workingOn = "bulk") }
        viewModelScope.launch {
            try {
                questions.bulkDelete(ids)
                _state.update { s ->
                    s.copy(
                        questions = s.questions.filter { it.questionId !in ids },
                        selectedQuestionIds = emptySet()
                    )
                }
                onComplete()
            } catch (e: Exception) {
                Logger.e("ManageQuestionsVM", "bulk delete failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }

    fun bulkMoveToSection(newSection: String, onComplete: () -> Unit, onError: (Throwable) -> Unit) {
        val ids = _state.value.selectedQuestionIds.toList()
        if (ids.isEmpty()) return

        _state.update { it.copy(workingOn = "bulk") }
        viewModelScope.launch {
            try {
                questions.bulkUpdateSection(ids, newSection)
                _state.update { s ->
                    s.copy(
                        questions = s.questions.map { if (it.questionId in ids) it.copy(section = newSection) else it },
                        selectedQuestionIds = emptySet()
                    )
                }
                onComplete()
            } catch (e: Exception) {
                Logger.e("ManageQuestionsVM", "bulk move failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }

    fun moveQuestion(questionId: String, moveUp: Boolean) {
        _state.update { s ->
            val list = s.questions.toMutableList()
            val index = list.indexOfFirst { it.questionId == questionId }
            if (index == -1) return@update s

            if (moveUp && index > 0) {
                val prev = list[index - 1]
                list[index - 1] = list[index].copy(orderIndex = prev.orderIndex)
                list[index] = prev.copy(orderIndex = list[index].orderIndex)
            } else if (!moveUp && index < list.size - 1) {
                val next = list[index + 1]
                list[index + 1] = list[index].copy(orderIndex = next.orderIndex)
                list[index] = next.copy(orderIndex = list[index].orderIndex)
            } else {
                return@update s
            }

            viewModelScope.launch {
                try {
                    questions.bulkUpdateOrder(list)
                } catch (e: Exception) {
                    Logger.e("ManageQuestionsVM", "order update failed", e)
                }
            }
            s.copy(questions = list)
        }
    }

    fun updateQuestion(
        updatedPublic: Question,
        updatedPrivate: com.studypur.quizx.creator.questions.QuestionPrivate?,
        onComplete: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        _state.update { it.copy(workingOn = updatedPublic.questionId) }
        viewModelScope.launch {
            try {
                questions.updateQuestion(updatedPublic, updatedPrivate)
                _state.update { s ->
                    val newPrivates = if (updatedPrivate != null) {
                        s.privateQuestions.toMutableMap().apply { put(updatedPrivate.questionId, updatedPrivate) }
                    } else {
                        s.privateQuestions
                    }
                    s.copy(
                        questions = s.questions.map { if (it.questionId == updatedPublic.questionId) updatedPublic else it },
                        privateQuestions = newPrivates
                    )
                }
                onComplete()
            } catch (e: Exception) {
                Logger.e("ManageQuestionsVM", "update failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }
}
"""

with open('feature/creator/src/main/java/com/studypur/quizx/creator/questions/ManageQuestionsViewModel.kt', 'w') as f:
    f.write(new_content)
