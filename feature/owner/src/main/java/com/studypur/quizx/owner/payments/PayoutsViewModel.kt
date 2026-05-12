package com.studypur.quizx.owner.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import com.studypur.quizx.creator.earnings.PayoutRequest
import com.studypur.quizx.data.earnings.EarningsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class PayoutsUiState(
    val isLoading: Boolean = true,
    val requests: List<PayoutRequest> = emptyList(),
    val workingOn: String? = null,
    val error: Throwable? = null
)

@HiltViewModel
class PayoutsViewModel @Inject constructor(
    private val earnings: EarningsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PayoutsUiState())
    val state: StateFlow<PayoutsUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = earnings.getPendingPayoutRequests()
                _state.update { it.copy(isLoading = false, requests = rows) }
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    /**
     * Approves or rejects a payout request via the
     * [processPayoutApproval] Cloud Function. The function atomically
     * settles the matching `earningsLedger` entries (splitting the last
     * one if the request amount doesn't align with whole entries) and
     * flips the request status. Client-side mutation of those rows
     * was the previous flow — fragile and unsafe. Now both writes
     * happen inside a single Firestore transaction server-side.
     */
    fun decide(requestId: String, decision: String, onMessage: (String) -> Unit) {
        if (_state.value.workingOn != null) return
        require(decision == "APPROVED" || decision == "REJECTED")
        _state.update { it.copy(workingOn = requestId) }
        viewModelScope.launch {
            try {
                val payload = mapOf("requestId" to requestId, "decision" to decision)
                FirebaseFunctions.getInstance()
                    .getHttpsCallable(FirebaseConfig.Function.PROCESS_PAYOUT_APPROVAL)
                    .call(payload)
                    .await()
                onMessage(if (decision == "APPROVED") "Payout approved." else "Payout rejected.")
                // Remove from the local pending list — the Cloud Function
                // flipped the status to APPROVED/REJECTED so the next
                // load() wouldn't return it anyway.
                _state.update { s ->
                    s.copy(requests = s.requests.filter { it.requestId != requestId })
                }
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "decide failed", e)
                onMessage("Failed: ${e.message ?: "unknown error"}")
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }
}
