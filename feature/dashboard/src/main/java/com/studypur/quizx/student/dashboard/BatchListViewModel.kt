package com.studypur.quizx.student.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.offline.CacheManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for [BatchList]. Combines a single content type with phase + error
 * so the screen can branch cleanly on `when` without juggling separate flags.
 */
data class BatchListUiState(
    val isLoading: Boolean = true,
    val batches: List<Batch> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class BatchListViewModel @Inject constructor(
    private val repository: BatchRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(BatchListUiState())
    val state: StateFlow<BatchListUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            // Cache fast-path so users see something while we refresh.
            // CacheManager lives in :app/offline/ — kept out of the data
            // module so the repo stays Firebase-only. We read here, then
            // write back after a successful fetch.
            val cached = runCatching { CacheManager.getCachedBatches(appContext) }.getOrNull().orEmpty()
            if (cached.isNotEmpty()) {
                _state.update { it.copy(batches = cached, isLoading = false) }
            }

            try {
                val fresh = repository.fetchBatches()
                runCatching { CacheManager.saveBatches(appContext, fresh) }
                _state.update { it.copy(batches = fresh, isLoading = false, error = null) }
            } catch (e: Exception) {
                Logger.w("BatchListVM", "fetchBatches failed (showing cached if any)", e)
                // Keep cached data visible if we have any; only surface error otherwise.
                _state.update {
                    if (it.batches.isEmpty()) it.copy(isLoading = false, error = e)
                    else it.copy(isLoading = false)
                }
            }
        }
    }
}
