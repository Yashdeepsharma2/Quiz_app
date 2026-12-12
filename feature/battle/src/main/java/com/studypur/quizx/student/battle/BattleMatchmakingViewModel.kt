package com.studypur.quizx.student.battle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.battle.BattleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MatchmakingUiState(
    val isSearching: Boolean = false,
    val matchedBattleId: String? = null,
    val error: String? = null
)

/**
 * Drives the "Find an opponent" screen. The flow is:
 *   1. User taps "Find match" — call joinBattleQueue.
 *   2. If matched immediately, navigate to arena right away.
 *   3. Otherwise sit watching our queue entry; when the opponent (or anyone)
 *      pairs with us via [BattleRepository.joinQueue], the server creates a
 *      battle doc and our queue entry is deleted. We re-issue join calls
 *      every few seconds to find a match (server is idempotent — a stale
 *      queue entry is overwritten).
 */
@HiltViewModel
class BattleMatchmakingViewModel @Inject constructor(
    private val repo: BattleRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MatchmakingUiState())
    val state: StateFlow<MatchmakingUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    fun startSearch(testId: String, displayName: String) {
        if (_state.value.isSearching) return
        _state.update { it.copy(isSearching = true, error = null, matchedBattleId = null) }
        com.studypur.quizx.common.Analytics.battleQueueJoin(testId)

        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            try {
                while (true) {
                    val result = repo.joinQueue(testId, displayName)
                    val battleId = result.battleId
                    if (result.matched && battleId != null) {
                        com.studypur.quizx.common.Analytics.battleMatched(testId, battleId)
                        _state.update { it.copy(isSearching = false, matchedBattleId = battleId) }
                        return@launch
                    }
                    // Re-issue every 4s to absorb opponents that joined after us.
                    kotlinx.coroutines.delay(4_000)
                }
            } catch (e: Exception) {
                Logger.e("BattleMatchmaking", "joinQueue failed", e)
                _state.update {
                    it.copy(isSearching = false, error = e.message ?: "Failed to find match")
                }
            }
        }
    }

    fun cancel() {
        pollJob?.cancel()
        pollJob = null
        viewModelScope.launch {
            runCatching { repo.cancelQueue() }
        }
        _state.update { it.copy(isSearching = false) }
    }

    override fun onCleared() {
        super.onCleared()
        cancel()
    }
}
