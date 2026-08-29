package com.studypur.quizx.student.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LeaderboardUiState(
    val isLoading: Boolean = true,
    val globalLeaders: List<LeaderboardItem> = emptyList(),
    val batchLeaders: List<LeaderboardItem> = emptyList(),
    val enrolledBatches: List<Batch> = emptyList(),
    val selectedBatchId: String? = null,
    val rankProfile: LeaderboardItem? = null,
    val error: Throwable? = null
)

/**
 * ViewModel for [LeaderboardScreen]. Composes:
 *  - `LeaderboardEngine.getGlobalLeaderboard` for global top 10
 *  - `LeaderboardEngine.getBatchLeaderboard(batchId)` for per-batch view
 *  - `EnrollmentRepository` + `BatchRepository` for the batch dropdown
 *
 * `LeaderboardEngine` itself still goes direct-to-Firestore. That refactor
 * is a separate piece — see the migration guide.
 */
@HiltViewModel
class LeaderboardViewModel @Inject constructor(
    private val enrollments: EnrollmentRepository,
    private val batches: BatchRepository,
    private val leaderboardEngine: LeaderboardEngine
) : ViewModel() {

    private val _state = MutableStateFlow(LeaderboardUiState())
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    fun loadInitial(userId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val global = leaderboardEngine.getGlobalLeaderboard()

                val batchIds = if (userId.isBlank()) emptyList()
                else enrollments.getEnrolledBatchIds(userId)
                val enrolled = if (batchIds.isEmpty()) emptyList()
                else batches.getBatchesByIds(batchIds)

                // Add batches created by the user (so creators can see leaderboards of their own batches)
                val createdBatches = if (userId.isBlank()) emptyList()
                else batches.getBatchesCreatedBy(userId)

                val allRelevantBatches = (enrolled + createdBatches).distinctBy { it.batchId }

                val firstBatchId = allRelevantBatches.firstOrNull()?.batchId

                _state.update {
                    it.copy(
                        isLoading = false,
                        globalLeaders = global,
                        enrolledBatches = allRelevantBatches,
                        selectedBatchId = firstBatchId,
                        rankProfile = global.firstOrNull { row -> row.userId == userId }
                    )
                }

                // Auto-load the first batch's leaderboard if available so
                // the user doesn't have to manually pick on initial load.
                if (firstBatchId != null) loadBatchBoard(firstBatchId)
            } catch (e: Exception) {
                Logger.e("LeaderboardVM", "loadInitial failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun selectBatch(batchId: String) {
        if (batchId == _state.value.selectedBatchId) return
        _state.update { it.copy(selectedBatchId = batchId) }
        loadBatchBoard(batchId)
    }

    private fun loadBatchBoard(batchId: String) {
        viewModelScope.launch {
            try {
                val rows = leaderboardEngine.getBatchLeaderboard(batchId)
                _state.update { it.copy(batchLeaders = rows) }
            } catch (e: Exception) {
                Logger.e("LeaderboardVM", "loadBatchBoard failed", e)
            }
        }
    }
}
