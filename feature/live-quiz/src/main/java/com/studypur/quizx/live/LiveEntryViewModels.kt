package com.studypur.quizx.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.live.LiveSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the "Create Live Session" form. The host picks a test (we receive
 * its testId) and an optional per-question seconds value, taps Create, and
 * we navigate to the Host screen with the new session id.
 */
@HiltViewModel
class LiveCreateViewModel @Inject constructor(
    private val repo: LiveSessionRepository
) : ViewModel() {

    data class UiState(
        val isCreating: Boolean = false,
        val createdSessionId: String? = null,
        val createdJoinCode: String? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun create(testId: String, hostDisplayName: String, perQuestionSeconds: Int?) {
        if (_state.value.isCreating) return
        _state.update { it.copy(isCreating = true, error = null) }
        viewModelScope.launch {
            try {
                val r = repo.createSession(testId, hostDisplayName, perQuestionSeconds)
                com.studypur.quizx.common.Analytics.liveSessionCreated(r.sessionId, testId)
                _state.update {
                    it.copy(
                        isCreating = false,
                        createdSessionId = r.sessionId,
                        createdJoinCode = r.joinCode
                    )
                }
            } catch (e: Exception) {
                Logger.e("LiveCreate", "createSession failed", e)
                _state.update { it.copy(isCreating = false, error = e.message ?: "Failed to create session") }
            }
        }
    }
}

/**
 * Drives the "Join with code" form for students. Posts the code to the
 * Cloud Function which resolves it to a sessionId and registers the
 * participant.
 */
@HiltViewModel
class LiveJoinViewModel @Inject constructor(
    private val repo: LiveSessionRepository
) : ViewModel() {

    data class UiState(
        val isJoining: Boolean = false,
        val joinedSessionId: String? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun join(code: String, displayName: String) {
        if (_state.value.isJoining) return
        val normalised = code.trim().uppercase()
        if (normalised.length != 6) {
            _state.update { it.copy(error = "Enter the 6-character code.") }
            return
        }
        _state.update { it.copy(isJoining = true, error = null) }
        viewModelScope.launch {
            try {
                val sessionId = repo.joinSession(normalised, displayName)
                com.studypur.quizx.common.Analytics.liveSessionJoined(sessionId)
                _state.update { it.copy(isJoining = false, joinedSessionId = sessionId) }
            } catch (e: Exception) {
                Logger.e("LiveJoin", "joinSession failed", e)
                _state.update {
                    it.copy(isJoining = false, error = e.message ?: "Couldn't join session")
                }
            }
        }
    }

    fun resetError() {
        _state.update { it.copy(error = null) }
    }
}
