package com.studypur.quizx.creator.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditQuizUiState(
    val isLoading: Boolean = true,
    val test: TestModel? = null,
    val loadError: Throwable? = null
)

@HiltViewModel
class EditQuizViewModel @Inject constructor(
    private val tests: TestRepository
) : ViewModel() {

    private val _state = MutableStateFlow(EditQuizUiState())
    val state: StateFlow<EditQuizUiState> = _state.asStateFlow()

    fun load(testId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, loadError = null) }
            try {
                val test = tests.getTest(testId)
                _state.update { it.copy(isLoading = false, test = test) }
            } catch (e: Exception) {
                Logger.e("EditQuizVM", "load failed", e)
                _state.update { it.copy(isLoading = false, loadError = e) }
            }
        }
    }
}
