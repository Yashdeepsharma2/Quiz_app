package com.studypur.quizx.owner.creatorrequests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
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
    val isLoading: Boolean = true,
    val requests: List<CreatorRequestModel> = emptyList()
)

@HiltViewModel
class ManageCreatorRequestsViewModel @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : ViewModel() {

    private val _state = MutableStateFlow(ManageCreatorRequestsState())
    val state: StateFlow<ManageCreatorRequestsState> = _state.asStateFlow()

    init {
        loadRequests()
    }

    private fun loadRequests() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            try {
                val snapshot = firestore.collection("creatorRequests")
                    .whereEqualTo("status", "PENDING")
                    .get()
                    .await()

                val requests = snapshot.toObjects(CreatorRequestModel::class.java)
                _state.update { it.copy(isLoading = false, requests = requests) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun processRequest(requestId: String, approve: Boolean) {
        viewModelScope.launch {
            try {
                functions.getHttpsCallable("processCreatorRequest")
                    .call(mapOf("requestId" to requestId, "approve" to approve))
                    .await()
                loadRequests()
            } catch (e: Exception) {
                // handle error
            }
        }
    }
}
