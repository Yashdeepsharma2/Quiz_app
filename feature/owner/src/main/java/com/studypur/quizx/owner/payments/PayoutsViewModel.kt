package com.studypur.quizx.owner.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import com.studypur.quizx.creator.earnings.CreatorPayoutDetails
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
    val payoutDetailsForCreator: String? = null,
    val payoutDetails: CreatorPayoutDetails? = null,
    val isLoadingPayoutDetails: Boolean = false,
    val payoutDetailsError: Throwable? = null,
    val statusFilter: String = "ALL",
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
                val rows = earnings.getAllPayoutRequests()
                _state.update { it.copy(isLoading = false, requests = rows, error = null) }
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    /** Load only the selected creator's payout details when an owner opens verification. */
    fun loadPayoutDetails(creatorId: String) {
        if (creatorId.isBlank()) return
        _state.update {
            it.copy(
                payoutDetailsForCreator = creatorId,
                payoutDetails = null,
                isLoadingPayoutDetails = true,
                payoutDetailsError = null
            )
        }
        viewModelScope.launch {
            try {
                val details = earnings.getPayoutDetails(creatorId)
                _state.update { current ->
                    if (current.payoutDetailsForCreator == creatorId) {
                        current.copy(isLoadingPayoutDetails = false, payoutDetails = details)
                    } else current
                }
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "payout destination load failed", e)
                _state.update { current ->
                    if (current.payoutDetailsForCreator == creatorId) {
                        current.copy(isLoadingPayoutDetails = false, payoutDetailsError = e)
                    } else current
                }
            }
        }
    }

    fun clearPayoutDetails() {
        _state.update {
            it.copy(
                payoutDetailsForCreator = null,
                payoutDetails = null,
                isLoadingPayoutDetails = false,
                payoutDetailsError = null
            )
        }
    }

    fun setStatusFilter(status: String) {
        require(status in PAYOUT_FILTERS)
        _state.update { it.copy(statusFilter = status) }
    }

    /**
     * Approves or rejects a payout request via the processPayoutApproval
     * Cloud Function. Approval atomically settles the matching earningsLedger
     * entries; all settlement decisions remain server-authorized.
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
                updateRequest(requestId) { it.copy(status = decision) }
                onMessage(if (decision == "APPROVED") "Payout approved and earnings settled." else "Payout rejected.")
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "decide failed", e)
                onMessage("Failed: ${e.message ?: "unknown error"}")
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }

    /** Records an already-completed transfer against one approved request. */
    fun markPaid(
        requestId: String,
        paymentReference: String,
        verifiedPayoutDetails: Boolean,
        onMessage: (String) -> Unit
    ) {
        if (_state.value.workingOn != null) return
        _state.update { it.copy(workingOn = requestId) }
        viewModelScope.launch {
            try {
                val payload = mapOf(
                    "requestId" to requestId,
                    "paymentReference" to paymentReference.trim(),
                    "verifiedPayoutDetails" to verifiedPayoutDetails
                )
                FirebaseFunctions.getInstance()
                    .getHttpsCallable(FirebaseConfig.Function.MARK_PAYOUT_PAID)
                    .call(payload)
                    .await()
                updateRequest(requestId) {
                    it.copy(
                        status = "PAID",
                        paymentReference = paymentReference.trim(),
                        payoutVerificationConfirmed = true
                    )
                }
                onMessage("Payout marked paid. Transfer reference recorded.")
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "mark paid failed", e)
                onMessage("Failed: ${e.message ?: "unknown error"}")
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }

    /**
     * Corrects only the app status from PAID to APPROVED. The server writes
     * an immutable audit record and deliberately leaves settled ledger rows
     * and any external bank/UPI transfer untouched.
     */
    fun revertPaidStatus(requestId: String, reason: String, onMessage: (String) -> Unit) {
        if (_state.value.workingOn != null) return
        _state.update { it.copy(workingOn = requestId) }
        viewModelScope.launch {
            try {
                val payload = mapOf("requestId" to requestId, "reason" to reason.trim())
                FirebaseFunctions.getInstance()
                    .getHttpsCallable(FirebaseConfig.Function.REVERT_PAYOUT_PAID)
                    .call(payload)
                    .await()
                updateRequest(requestId) {
                    it.copy(status = "APPROVED", payoutStatusRevertReason = reason.trim())
                }
                onMessage("Paid status reverted to approved. No transfer or earnings ledger was changed.")
            } catch (e: Exception) {
                Logger.e("PayoutsVM", "revert paid status failed", e)
                onMessage("Failed: ${e.message ?: "unknown error"}")
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }

    private fun updateRequest(
        requestId: String,
        transform: (PayoutRequest) -> PayoutRequest
    ) {
        _state.update { state ->
            state.copy(requests = state.requests.map { request ->
                if (request.requestId == requestId) transform(request) else request
            })
        }
    }

    private companion object {
        val PAYOUT_FILTERS = setOf("ALL", "PENDING", "APPROVED", "PAID", "REJECTED")
    }
}
