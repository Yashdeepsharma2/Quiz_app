package com.studypur.quizx.owner.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.finance.RevenueReport
import com.studypur.quizx.data.finance.FinanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RevenueReportsUiState(
    val isLoading: Boolean = true,
    val report: RevenueReport? = null,
    val fromMillis: Long = 0L,
    val toMillis: Long = 0L,
    val error: Throwable? = null
)

@HiltViewModel
class RevenueReportsViewModel @Inject constructor(
    private val finance: FinanceRepository
) : ViewModel() {
    private val _state = MutableStateFlow(RevenueReportsUiState())
    val state: StateFlow<RevenueReportsUiState> = _state.asStateFlow()

    fun loadPeriod(days: Int) {
        val (from, to) = financeDateRange(days)
        _state.update { it.copy(isLoading = true, fromMillis = from, toMillis = to, error = null) }
        viewModelScope.launch {
            try {
                val report = finance.getRevenueReport(from, to)
                _state.update { it.copy(isLoading = false, report = report) }
            } catch (error: Exception) {
                Logger.e("RevenueReportsVM", "load failed", error)
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }

    init { loadPeriod(30) }
}
