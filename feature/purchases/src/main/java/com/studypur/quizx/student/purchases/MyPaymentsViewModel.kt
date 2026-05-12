package com.studypur.quizx.student.purchases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.payments.PaymentRepository
import com.studypur.quizx.payment.Payment
import com.studypur.quizx.payment.RefundRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MyPaymentsUiState(
    val isLoading: Boolean = true,
    val payments: List<Payment> = emptyList(),
    /**
     * Refund-request status for any payment that has one. Keyed by
     * `paymentId` so the UI can quickly look up while rendering each
     * payment row. A payment with no entry is refundable; one with
     * `STATUS_PENDING` shows "Refund pending"; APPROVED/REJECTED show
     * a corresponding final state.
     */
    val refundsByPaymentId: Map<String, RefundRequest> = emptyMap(),
    val refundError: String? = null,
    val isSubmittingRefund: Boolean = false,
    val error: Throwable? = null
)

@HiltViewModel
class MyPaymentsViewModel @Inject constructor(
    private val repo: PaymentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MyPaymentsUiState())
    val state: StateFlow<MyPaymentsUiState> = _state.asStateFlow()

    fun bind(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            try {
                // We combine both flows so the UI updates the moment a
                // refund moves to APPROVED / REJECTED on the server side.
                repo.observePaymentsForUser(userId)
                    .combine(repo.observeRefundRequestsForUser(userId)) { payments, refunds ->
                        payments to refunds.associateBy { it.paymentId }
                    }
                    .collect { (payments, refunds) ->
                        _state.update {
                            it.copy(
                                isLoading = false,
                                payments = payments,
                                refundsByPaymentId = refunds
                            )
                        }
                    }
            } catch (e: Exception) {
                Logger.e("MyPaymentsVM", "observe failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun requestRefund(paymentId: String, reason: String, onResult: (Boolean) -> Unit) {
        if (_state.value.isSubmittingRefund) return
        _state.update { it.copy(isSubmittingRefund = true, refundError = null) }
        viewModelScope.launch {
            try {
                repo.requestRefund(paymentId, reason)
                onResult(true)
            } catch (e: Exception) {
                Logger.e("MyPaymentsVM", "requestRefund failed", e)
                _state.update { it.copy(refundError = e.message ?: "Refund failed") }
                onResult(false)
            } finally {
                _state.update { it.copy(isSubmittingRefund = false) }
            }
        }
    }

    fun clearRefundError() {
        _state.update { it.copy(refundError = null) }
    }
}
