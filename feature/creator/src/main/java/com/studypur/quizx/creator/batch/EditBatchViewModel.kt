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

data class EditBatchUiState(
    val isLoading: Boolean = true,
    val batch: Batch? = null,
    val loadError: Throwable? = null
)

@HiltViewModel
class EditBatchViewModel @Inject constructor(
    private val batches: BatchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(EditBatchUiState())
    val state: StateFlow<EditBatchUiState> = _state.asStateFlow()

    fun load(batchId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, loadError = null) }
            try {
                val batch = batches.getBatch(batchId)
                _state.update { it.copy(isLoading = false, batch = batch) }
            } catch (e: Exception) {
                Logger.e("EditBatchVM", "load failed", e)
                _state.update { it.copy(isLoading = false, loadError = e) }
            }
        }
    }
}
