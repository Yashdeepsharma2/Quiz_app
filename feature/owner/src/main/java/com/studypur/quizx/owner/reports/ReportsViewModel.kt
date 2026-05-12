package com.studypur.quizx.owner.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.reports.OperationsReportRepository
import com.studypur.quizx.data.reports.PendingCounts
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReportsUiState(
    val isLoading: Boolean = true,
    val counts: PendingCounts? = null,
    val error: Throwable? = null
)

@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val ops: OperationsReportRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ReportsUiState())
    val state: StateFlow<ReportsUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val counts = ops.getPendingCounts()
                _state.update { it.copy(isLoading = false, counts = counts) }
            } catch (e: Exception) {
                Logger.e("ReportsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
