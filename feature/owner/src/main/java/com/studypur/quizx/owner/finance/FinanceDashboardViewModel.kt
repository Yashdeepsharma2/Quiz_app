package com.studypur.quizx.owner.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.finance.FinanceDashboard
import com.studypur.quizx.data.finance.FinanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FinanceDashboardUiState(
    val isLoading: Boolean = true,
    val dashboard: FinanceDashboard? = null,
    val error: Throwable? = null
)

@HiltViewModel
class FinanceDashboardViewModel @Inject constructor(
    private val finance: FinanceRepository
) : ViewModel() {

    private val _state = MutableStateFlow(FinanceDashboardUiState())
    val state: StateFlow<FinanceDashboardUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                _state.update { it.copy(isLoading = false, dashboard = finance.getDashboard()) }
            } catch (error: Exception) {
                Logger.e("FinanceDashboardVM", "load failed", error)
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }
}
