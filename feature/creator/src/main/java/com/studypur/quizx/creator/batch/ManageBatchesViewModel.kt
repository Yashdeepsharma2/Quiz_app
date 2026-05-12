package com.studypur.quizx.creator.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.batch.BatchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ManageBatchesUiState(
    val isLoading: Boolean = true,
    val batches: List<Batch> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ManageBatchesViewModel @Inject constructor(
    private val repo: BatchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageBatchesUiState())
    val state: StateFlow<ManageBatchesUiState> = _state.asStateFlow()

    private var lastUserId: String? = null

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        lastUserId = userId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.getBatchesCreatedBy(userId)
                _state.update { it.copy(isLoading = false, batches = rows) }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun delete(batchId: String) {
        viewModelScope.launch {
            try {
                repo.deleteBatch(batchId)
                // Optimistically remove from the in-memory list rather than
                // refetching to keep the UI snappy.
                _state.update { s -> s.copy(batches = s.batches.filter { it.batchId != batchId }) }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "delete failed", e)
                _state.update { it.copy(error = e) }
            }
        }
    }
}
