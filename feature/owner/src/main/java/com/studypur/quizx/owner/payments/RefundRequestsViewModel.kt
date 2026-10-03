package com.studypur.quizx.owner.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import com.studypur.quizx.payment.RefundRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class RefundRequestsUiState(
    val isLoading: Boolean = true,
    val requests: List<RefundRequest> = emptyList(),
    val workingOn: String? = null,
    val error: Throwable? = null
)

@HiltViewModel
class RefundRequestsViewModel @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : ViewModel() {

    private val _state = MutableStateFlow(RefundRequestsUiState())
    val state: StateFlow<RefundRequestsUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = firestore.collection("refundRequests")
                    .whereEqualTo("status", RefundRequest.STATUS_PENDING)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .get()
                    .await()
                    .toObjects(RefundRequest::class.java)
                _state.update { it.copy(isLoading = false, requests = rows) }
            } catch (error: Exception) {
                Logger.e("RefundRequestsVM", "load failed", error)
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }

    fun decide(requestId: String, action: String, onMessage: (String) -> Unit) {
        if (_state.value.workingOn != null) return
        require(action == ACTION_APPROVE || action == ACTION_REJECT)
        _state.update { it.copy(workingOn = requestId) }
        viewModelScope.launch {
            try {
                val payload = mapOf("refundRequestId" to requestId, "action" to action)
                val result = functions.getHttpsCallable(FirebaseConfig.Function.PROCESS_REFUND)
                    .call(payload)
                    .await()
                val resultData = result.data as? Map<*, *>
                val message = resultData?.get("message") as? String
                onMessage(message ?: if (action == ACTION_APPROVE) "Refund processed." else "Refund rejected.")
                _state.update { state ->
                    state.copy(requests = state.requests.filterNot { it.refundRequestId == requestId })
                }
            } catch (error: Exception) {
                Logger.e("RefundRequestsVM", "decision failed", error)
                onMessage("Failed: ${error.message ?: "unknown error"}")
            } finally {
                _state.update { it.copy(workingOn = null) }
            }
        }
    }

    private companion object {
        const val ACTION_APPROVE = "APPROVE"
        const val ACTION_REJECT = "REJECT"
    }
}
