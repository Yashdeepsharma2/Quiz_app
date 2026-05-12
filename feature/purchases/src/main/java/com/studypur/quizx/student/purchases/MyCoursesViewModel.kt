package com.studypur.quizx.student.purchases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MyCoursesUiState(
    val isLoading: Boolean = true,
    val batches: List<Batch> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class MyCoursesViewModel @Inject constructor(
    private val enrollments: EnrollmentRepository,
    private val batches: BatchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MyCoursesUiState())
    val state: StateFlow<MyCoursesUiState> = _state.asStateFlow()

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val batchIds = enrollments.getEnrolledBatchIds(userId)
                val rows = if (batchIds.isEmpty()) emptyList()
                else batches.getBatchesByIds(batchIds)
                _state.update { it.copy(isLoading = false, batches = rows) }
            } catch (e: Exception) {
                Logger.e("MyCoursesVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
