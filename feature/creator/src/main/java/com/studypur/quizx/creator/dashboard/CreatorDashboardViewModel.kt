package com.studypur.quizx.creator.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.data.earnings.EarningsRepository
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatorDashboardUiState(
    val isLoading: Boolean = true,
    val totalEarnings: Double = 0.0,
    val pendingPayouts: Double = 0.0,
    val totalQuizAttempts: Int = 0,
    val pinnedQuizzes: List<TestModel> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class CreatorDashboardViewModel @Inject constructor(
    private val testRepository: TestRepository,
    private val earningsRepository: EarningsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CreatorDashboardUiState())
    val state: StateFlow<CreatorDashboardUiState> = _state.asStateFlow()

    fun loadData(creatorId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // Fetch tests
                val tests = testRepository.getTestsCreatedBy(creatorId)
                val pinned = tests.filter { it.isPinned }
                val attempts = tests.sumOf { it.attemptCount }

                // Fetch earnings
                val entries = earningsRepository.getAllEntriesForCreator(creatorId)
                val requests = earningsRepository.getPayoutRequestsForCreator(creatorId)

                _state.update {
                    it.copy(
                        isLoading = false,
                        totalQuizAttempts = attempts,
                        pinnedQuizzes = pinned,
                        totalEarnings = entries.sumOf { it.creatorShare },
                        pendingPayouts = requests.filter { it.status == "PENDING" }.sumOf { it.amount }
                    )
                }
            } catch (e: Exception) {
                Logger.e("CreatorDashboardVM", "Failed to load dashboard data", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }
}
