package com.studypur.quizx.student.battle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.data.battle.BattleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BattleArenaUiState(
    val battle: Battle? = null,
    val questions: List<Question> = emptyList(),
    val currentUserId: String = "",
    val secondsRemainingForCurrent: Int = 0,
    val isSubmitting: Boolean = false,
    val error: String? = null
) {
    val you: BattlePlayer? get() = battle?.playerFor(currentUserId)
    val opponent: BattlePlayer? get() = battle?.opponentFor(currentUserId)
    val currentQuestionIndex: Int get() = you?.currentAnswerIndex ?: 0
    val currentQuestion: Question?
        get() = questions.getOrNull(currentQuestionIndex)
    val isCompleted: Boolean get() = battle?.statusEnum == BattleStatus.COMPLETED
}

@HiltViewModel
class BattleArenaViewModel @Inject constructor(
    private val repo: BattleRepository
) : ViewModel() {

    private val _state = MutableStateFlow(BattleArenaUiState())
    val state: StateFlow<BattleArenaUiState> = _state.asStateFlow()

    private var observeJob: Job? = null
    private var timerJob: Job? = null
    private var lastTimedQuestionIndex: Int = -1
    private var battleId: String? = null

    fun bind(battleId: String, currentUserId: String) {
        if (this.battleId == battleId) return
        this.battleId = battleId
        _state.update { it.copy(currentUserId = currentUserId) }

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            repo.observeBattle(battleId).collect { battle ->
                if (battle == null) return@collect
                val previous = _state.value.battle
                val needFetch = _state.value.questions.isEmpty() && battle.questionIds.isNotEmpty()
                _state.update { it.copy(battle = battle) }
                if (previous?.statusEnum != BattleStatus.COMPLETED &&
                    battle.statusEnum == BattleStatus.COMPLETED
                ) {
                    val outcome = battle.outcomeFor(_state.value.currentUserId).name
                    com.studypur.quizx.common.Analytics.battleCompleted(battle.battleId, outcome)
                }
                if (needFetch) {
                    runCatching { repo.fetchQuestions(battle.questionIds) }
                        .onSuccess { qs -> _state.update { it.copy(questions = qs) } }
                        .onFailure { e ->
                            Logger.e("BattleArena", "fetchQuestions failed", e)
                            _state.update { it.copy(error = e.message ?: "Failed to load questions") }
                        }
                }
                restartTimerIfQuestionAdvanced(battle)
            }
        }
    }

    /** Per-question timer reset when the player's currentAnswerIndex advances. */
    private fun restartTimerIfQuestionAdvanced(battle: Battle) {
        val you = battle.playerFor(_state.value.currentUserId) ?: return
        val idx = you.currentAnswerIndex
        if (idx >= battle.totalQuestions) {
            timerJob?.cancel()
            _state.update { it.copy(secondsRemainingForCurrent = 0) }
            return
        }
        if (idx == lastTimedQuestionIndex) return
        lastTimedQuestionIndex = idx

        timerJob?.cancel()
        val total = battle.perQuestionSeconds
        timerJob = viewModelScope.launch {
            var remaining = total
            while (remaining >= 0) {
                _state.update { it.copy(secondsRemainingForCurrent = remaining) }
                if (remaining == 0) {
                    // Auto-submit empty answer to advance. Uses the force
                    // submit API so a small network delay after the local
                    // timer hits zero doesn't get rejected as late.
                    forceSubmitCurrent()
                    return@launch
                }
                kotlinx.coroutines.delay(1_000)
                remaining -= 1
            }
        }
    }

    fun submit(selectedAnswer: String?) {
        val bId = battleId ?: return
        val state = _state.value
        if (state.isSubmitting) return
        val you = state.you ?: return
        if (you.currentAnswerIndex >= (state.battle?.totalQuestions ?: 0)) return

        _state.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            try {
                repo.submitAnswer(bId, you.currentAnswerIndex, selectedAnswer)
            } catch (e: Exception) {
                Logger.e("BattleArena", "submitAnswer failed", e)
                _state.update { it.copy(error = e.message ?: "Failed to submit") }
            } finally {
                _state.update { it.copy(isSubmitting = false) }
            }
        }
    }

    private fun forceSubmitCurrent() {
        val bId = battleId ?: return
        val state = _state.value
        if (state.isSubmitting) return
        val you = state.you ?: return
        if (you.currentAnswerIndex >= (state.battle?.totalQuestions ?: 0)) return

        _state.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            try {
                repo.forceSubmitAttempt(bId, you.currentAnswerIndex)
            } catch (e: Exception) {
                Logger.e("BattleArena", "forceSubmitAttempt failed", e)
                _state.update { it.copy(error = e.message ?: "Failed to auto-submit") }
            } finally {
                _state.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun forfeit() {
        val bId = battleId ?: return
        com.studypur.quizx.common.Analytics.battleForfeit(bId)
        viewModelScope.launch {
            runCatching { repo.forfeit(bId) }
                .onFailure { e ->
                    Logger.w("BattleArena", "forfeit failed", e)
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        observeJob?.cancel()
        timerJob?.cancel()
    }
}
