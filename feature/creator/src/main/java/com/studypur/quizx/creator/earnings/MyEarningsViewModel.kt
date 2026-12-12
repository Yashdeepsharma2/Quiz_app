package com.studypur.quizx.creator.earnings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.earnings.EarningsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MyEarningsUiState(
    val isLoading: Boolean = true,
    val ledgerEntries: List<EarningsLedger> = emptyList(),
    val error: Throwable? = null
) {
    val totalEarned: Double get() = ledgerEntries.sumOf { it.creatorShare }
    val totalAvailable: Double
        get() = ledgerEntries.filter { it.status == "EARNED" }.sumOf { it.creatorShare }
    val totalSettled: Double
        get() = ledgerEntries.filter { it.status == "SETTLED" }.sumOf { it.creatorShare }

    val thisMonthEarned: Double
        get() {
            // Filter earnings in the last 30 days dynamically instead of using a dummy multiplier
            val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)
            return ledgerEntries.filter { it.createdAt >= thirtyDaysAgo }.sumOf { it.creatorShare }
        }
}

@HiltViewModel
class MyEarningsViewModel @Inject constructor(
    private val earnings: EarningsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MyEarningsUiState())
    val state: StateFlow<MyEarningsUiState> = _state.asStateFlow()

    fun load(creatorId: String) {
        if (creatorId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // MyEarnings displays totals across both EARNED and
                // SETTLED entries (running history), so use the all-status
                // fetch. RequestPayout uses the EARNED-only variant to
                // compute payout-eligible balance.
                val rows = earnings.getAllEntriesForCreator(creatorId)
                _state.update { it.copy(isLoading = false, ledgerEntries = rows) }
            } catch (e: Exception) {
                Logger.e("MyEarningsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
