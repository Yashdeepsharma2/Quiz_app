package com.studypur.quizx.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.data.live.LiveSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Student's view of a live session: subscribes to the session doc + their
 * own participant doc + the leaderboard, and exposes a single submit method.
 */
@HiltViewModel
class LiveStudentViewModel @Inject constructor(
    private val repo: LiveSessionRepository
) : ViewModel() {

    data class UiState(
        val session: LiveSession? = null,
        val me: LiveParticipant? = null,
        val questions: List<Question> = emptyList(),
        val leaderboard: List<LiveParticipant> = emptyList(),
        val isSubmitting: Boolean = false,
        val secondsRemaining: Int = 0,
        val error: String? = null
    ) {
        val computed: LiveComputedState
            get() = LiveStateEngine.compute(session, me)
        val phase: LiveUiPhase
            get() = computed.phase
        val currentQuestion: Question?
            get() = questions.getOrNull(session?.currentQuestionIndex ?: -1)
        val canAnswer: Boolean
            get() = computed.canAnswer
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var sessionJob: Job? = null
    private var meJob: Job? = null
    private var leaderboardJob: Job? = null
    private var timerJob: Job? = null
    private var sessionId: String? = null

    fun bind(sessionId: String, currentUserId: String) {
        if (this.sessionId == sessionId) return
        this.sessionId = sessionId

        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            repo.observeSession(sessionId).collect { session ->
                if (session == null) return@collect
                val needFetch = _state.value.questions.isEmpty() && session.questionIds.isNotEmpty()
                _state.update { it.copy(session = session) }
                if (needFetch) {
                    runCatching { repo.fetchQuestions(session.questionIds) }
                        .onSuccess { qs -> _state.update { it.copy(questions = qs) } }
                        .onFailure { e ->
                            Logger.e("LiveStudent", "fetchQuestions failed", e)
                            _state.update { it.copy(error = e.message ?: "Failed to load questions") }
                        }
                }
                restartTimerIfNeeded(session)
            }
        }

        meJob?.cancel()
        meJob = viewModelScope.launch {
            repo.observeMyParticipant(sessionId, currentUserId).collect { p ->
                _state.update { it.copy(me = p) }
            }
        }

        leaderboardJob?.cancel()
        leaderboardJob = viewModelScope.launch {
            repo.observeLeaderboard(sessionId, limit = 50).collect { rows ->
                _state.update { it.copy(leaderboard = LiveStateEngine.rankParticipants(rows).map { row -> row.participant }) }
            }
        }
    }

    private fun restartTimerIfNeeded(session: LiveSession) {
        timerJob?.cancel()
        if (session.statusEnum != LiveSessionStatus.IN_QUESTION) {
            _state.update { it.copy(secondsRemaining = 0) }
            return
        }
        val endsAt = session.currentQuestionEndsAt
        timerJob = viewModelScope.launch {
            while (true) {
                val computed = LiveStateEngine.compute(session, _state.value.me)
                val displaySeconds = when (computed.phase) {
                    LiveUiPhase.STARTING -> computed.secondsUntilStart
                    LiveUiPhase.IN_QUESTION -> computed.secondsRemaining
                    else -> 0
                }
                _state.update { it.copy(secondsRemaining = displaySeconds) }
                if (computed.phase == LiveUiPhase.TIME_UP) break
                kotlinx.coroutines.delay(500)
            }
        }
    }

    fun submit(selectedAnswer: String?) {
        val sId = sessionId ?: return
        val s = _state.value
        if (!s.canAnswer || s.isSubmitting) return
        val idx = s.session?.currentQuestionIndex ?: return

        _state.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            try {
                repo.submitAnswer(sId, idx, selectedAnswer)
            } catch (e: Exception) {
                Logger.e("LiveStudent", "submitAnswer failed", e)
                _state.update { it.copy(error = e.message ?: "Failed to submit") }
            } finally {
                _state.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun leave(onDone: () -> Unit) {
        val sId = sessionId ?: return
        viewModelScope.launch {
            try {
                repo.leaveSession(sId)
            } catch (e: Exception) {
                Logger.e("LiveStudent", "leave failed", e)
            } finally {
                onDone()
            }
        }
    }

    fun myRank(): Int? {
        val userId = _state.value.me?.userId ?: return null
        return LiveStateEngine.rankParticipants(_state.value.leaderboard)
            .firstOrNull { it.participant.userId == userId }
            ?.rank
    }

    override fun onCleared() {
        super.onCleared()
        sessionJob?.cancel()
        meJob?.cancel()
        leaderboardJob?.cancel()
        timerJob?.cancel()
    }
}
