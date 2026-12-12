package com.studypur.quizx.owner.creatorrequests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctionsException
import com.studypur.quizx.core.ui.R
import kotlinx.coroutines.CancellationException
import com.google.firebase.functions.FirebaseFunctions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

data class CreatorRequestModel(
    val requestId: String = "",
    val userId: String = "",
    val displayName: String = "",
    val subjects: String = "",
    val experience: String = "",
    val portfolioUrl: String = "",
    val bio: String = ""
)

data class ManageCreatorRequestsState(
    val isLoading: Boolean = false,
    val error: Int? = null,
    val requests: List<CreatorRequestModel> = emptyList()
)

@HiltViewModel
class ManageCreatorRequestsViewModel @Inject constructor(
    private val functions: FirebaseFunctions
) : ViewModel() {

    private val _state = MutableStateFlow(ManageCreatorRequestsState())
    val state: StateFlow<ManageCreatorRequestsState> = _state.asStateFlow()

    init {
        loadRequests()
    }

    fun loadRequests() = runRequest(null, false)

    fun processRequest(requestId: String, approve: Boolean) = runRequest(requestId, approve)

    private fun runRequest(requestId: String?, approve: Boolean) {
        if (state.value.isLoading) return
        _state.value = ManageCreatorRequestsState(isLoading = true)
        viewModelScope.launch {
            try {
                if (requestId != null) {
                    val result = functions.getHttpsCallable("processCreatorRequest")
                        .call(mapOf("requestId" to requestId, "approve" to approve)).await().data as Map<*, *>
                    check(result["success"] == true)
                }
                val response = functions.getHttpsCallable("listCreatorRequests").call().await().data as Map<*, *>
                check(response["success"] == true)
                val requests = (response["data"] as List<*>).map { row ->
                    val item = row as Map<*, *>
                    CreatorRequestModel(item["requestId"] as String, item["userId"] as String,
                        item["displayName"] as String, item["subjects"] as String, item["experience"] as String,
                        item["portfolioUrl"] as String, item["bio"] as String)
                }
                _state.value = ManageCreatorRequestsState(requests = requests)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val message = when ((e as? FirebaseFunctionsException)?.code) {
                    FirebaseFunctionsException.Code.PERMISSION_DENIED -> R.string.role_denied
                    FirebaseFunctionsException.Code.FAILED_PRECONDITION -> R.string.application_conflict
                    else -> R.string.role_retry
                }
                _state.value = ManageCreatorRequestsState(error = message)
            }
        }
    }
}
