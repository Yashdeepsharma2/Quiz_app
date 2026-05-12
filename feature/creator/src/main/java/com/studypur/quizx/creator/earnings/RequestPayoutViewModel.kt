package com.studypur.quizx.creator.earnings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.earnings.EarningsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RequestPayoutUiState(
    val isLoading: Boolean = true,
    val availableAmount: Double = 0.0,
    val isSubmitting: Boolean = false,
    val error: Throwable? = null
)

@HiltViewModel
class RequestPayoutViewModel @Inject constructor(
    private val earnings: EarningsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(RequestPayoutUiState())
    val state: StateFlow<RequestPayoutUiState> = _state.asStateFlow()

    fun load(creatorId: String) {
        if (creatorId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // Earned total + pending payout requests in parallel.
                val (earnedTotal, pendingRequests) = coroutineScope {
                    val earnedAsync = async { earnings.getEarnedTotalForCreator(creatorId) }
                    val pendingAsync = async { earnings.getPayoutRequestsForCreator(creatorId) }
                    earnedAsync.await() to pendingAsync.await()
                }
                val pendingAmount = pendingRequests
                    .filter { it.status == "PENDING" }
                    .sumOf { it.amount }
                val available = (earnedTotal - pendingAmount).coerceAtLeast(0.0)
                _state.update { it.copy(isLoading = false, availableAmount = available) }
            } catch (e: Exception) {
                Logger.e("RequestPayoutVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    /**
     * Files a payout request. Caller validates the amount range +
     * insufficient-balance case before calling, so the VM can stay
     * focused on the I/O. We return a Result so the screen can show a
     * specific error message on failure.
     */
    fun submit(
        creatorId: String,
        amount: Double,
        onSuccess: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSubmitting) return
        _state.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
                earnings.createPayoutRequest(creatorId, amount)
                _state.update { it.copy(isSubmitting = false) }
                onSuccess()
            } catch (e: Exception) {
                Logger.e("RequestPayoutVM", "submit failed", e)
                _state.update { it.copy(isSubmitting = false) }
                onError(e)
            }
        }
    }
}
