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
 * Host's view of a live session. Subscribes to the session doc and the
 * leaderboard, and exposes start/advance/end controls. The host doesn't
 * answer questions themselves — they pace the room and watch scores climb.
 */
@HiltViewModel
class LiveHostViewModel @Inject constructor(
    private val repo: LiveSessionRepository
) : ViewModel() {

    data class UiState(
        val session: LiveSession? = null,
        val questions: List<Question> = emptyList(),
        val leaderboard: List<LiveParticipant> = emptyList(),
        val isWorking: Boolean = false,
        val error: String? = null,
        val secondsRemaining: Int = 0
    ) {
        val computed: LiveComputedState
            get() = LiveStateEngine.compute(session, null)
        val phase: LiveUiPhase
            get() = computed.phase
        val currentQuestion: Question?
            get() = questions.getOrNull(session?.currentQuestionIndex ?: -1)
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var sessionJob: Job? = null
    private var leaderboardJob: Job? = null
    private var timerJob: Job? = null
    private var sessionId: String? = null

    fun bind(sessionId: String) {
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
                            Logger.e("LiveHost", "fetchQuestions failed", e)
                            _state.update { it.copy(error = e.message ?: "Failed to load questions") }
                        }
                }
                restartTimerIfNeeded(session)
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
                val computed = LiveStateEngine.compute(session, null)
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

    fun start() = call("start") { sId ->
        repo.startSession(sId)
        com.studypur.quizx.common.Analytics.liveSessionStarted(sId)
    }
    fun advance() = call("advance") { sId -> repo.advanceSession(sId) }
    fun end() = call("end") { sId ->
        repo.endSession(sId)
        com.studypur.quizx.common.Analytics.liveSessionEnded(
            sId,
            _state.value.session?.totalQuestions ?: 0
        )
    }

    private fun call(label: String, block: suspend (String) -> Unit) {
        val sId = sessionId ?: return
        if (_state.value.isWorking) return
        _state.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            try {
                block(sId)
            } catch (e: Exception) {
                Logger.e("LiveHost", "$label failed", e)
                _state.update { it.copy(error = e.message ?: "Failed") }
            } finally {
                _state.update { it.copy(isWorking = false) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        sessionJob?.cancel()
        leaderboardJob?.cancel()
        timerJob?.cancel()
    }
}
