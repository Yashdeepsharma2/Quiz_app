package com.studypur.quizx.creator.attempts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.test.TestAttemptRepository
import com.studypur.quizx.test_engine.TestAttempt
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ManageAttemptsUiState(
    val isLoading: Boolean = false,
    val attempts: List<TestAttempt> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class ManageAttemptsViewModel @Inject constructor(
    private val attemptRepo: TestAttemptRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageAttemptsUiState())
    val state: StateFlow<ManageAttemptsUiState> = _state.asStateFlow()

    private var currentTestId: String? = null

    fun loadRecentAttempts(testId: String) {
        currentTestId = testId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val recent = attemptRepo.getRecentAttemptsForTest(testId)
                _state.update { it.copy(isLoading = false, attempts = recent) }
            } catch (e: Exception) {
                Logger.e("ManageAttemptsVM", "Failed to load attempts", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun deleteAttempt(attemptId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                attemptRepo.deleteAttempt(attemptId)
                _state.update { state ->
                    state.copy(
                        isLoading = false,
                        attempts = state.attempts.filter { it.attemptId != attemptId }
                    )
                }
                onDeleted()
            } catch (e: Exception) {
                Logger.e("ManageAttemptsVM", "Failed to delete attempt", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }
}
