package com.studypur.quizx.owner.content

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.data.batch.BatchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModerateContentUiState(
    val isLoading: Boolean = true,
    val batches: List<Batch> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ModerateContentViewModel @Inject constructor(
    private val batches: BatchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ModerateContentUiState())
    val state: StateFlow<ModerateContentUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = batches.fetchBatches()
                _state.update { it.copy(isLoading = false, batches = rows) }
            } catch (e: Exception) {
                Logger.e("ModerateContentVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun delete(batchId: String) {
        // Optimistic delete; on failure, reload to restore.
        val before = _state.value.batches
        _state.update { s -> s.copy(batches = s.batches.filter { it.batchId != batchId }) }
        viewModelScope.launch {
            try {
                batches.deleteBatch(batchId)
            } catch (e: Exception) {
                Logger.e("ModerateContentVM", "delete failed", e)
                _state.update { it.copy(batches = before) }
            }
        }
    }
}
