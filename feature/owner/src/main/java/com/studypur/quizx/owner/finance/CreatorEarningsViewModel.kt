package com.studypur.quizx.owner.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.finance.CreatorEarningsResult
import com.studypur.quizx.data.finance.FinanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatorEarningsUiState(
    val isLoading: Boolean = true,
    val result: CreatorEarningsResult? = null,
    val error: Throwable? = null
)

@HiltViewModel
class CreatorEarningsViewModel @Inject constructor(
    private val finance: FinanceRepository
) : ViewModel() {
    private val _state = MutableStateFlow(CreatorEarningsUiState())
    val state: StateFlow<CreatorEarningsUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                _state.update { it.copy(isLoading = false, result = finance.getCreatorEarnings()) }
            } catch (error: Exception) {
                Logger.e("CreatorEarningsVM", "load failed", error)
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }
}
