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

data class AddQuestionUiState(
    val isSaving: Boolean = false,
    val isEnhancingExplanation: Boolean = false
)

@HiltViewModel
class AddQuestionViewModel @Inject constructor(
    private val questions: QuestionRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AddQuestionUiState())
    val state: StateFlow<AddQuestionUiState> = _state.asStateFlow()

    fun saveOne(
        public: Question,
        private: QuestionPrivate,
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                questions.addQuestion(public, private)
                onSaved()
            } catch (e: Exception) {
                Logger.e("AddQuestionVM", "saveOne failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }

    fun enhanceExplanation(
        topic: String,
        question: String,
        currentExplanation: String,
        onEnhanced: (String) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isEnhancingExplanation) return
        _state.update { it.copy(isEnhancingExplanation = true) }
        viewModelScope.launch {
            try {
                val enhanced = AIGenerator.enhanceExplanation(topic, question, currentExplanation)
                onEnhanced(enhanced)
            } catch (e: Exception) {
                Logger.e("AddQuestionVM", "enhanceExplanation failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isEnhancingExplanation = false) }
            }
        }
    }

    fun bulkUpload(
        testId: String,
        parsed: List<ParsedQuestion>,
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                questions.bulkAddParsed(testId, parsed)
                onSaved()
            } catch (e: Exception) {
                Logger.e("AddQuestionVM", "bulkUpload failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
