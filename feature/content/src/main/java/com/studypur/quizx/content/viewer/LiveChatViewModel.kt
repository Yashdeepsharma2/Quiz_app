package com.studypur.quizx.content.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.livechat.LiveChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LiveChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isHandRaised: Boolean = false
)

@HiltViewModel
class LiveChatViewModel @Inject constructor(
    private val chat: LiveChatRepository
) : ViewModel() {

    private val _state = MutableStateFlow(LiveChatUiState())
    val state: StateFlow<LiveChatUiState> = _state.asStateFlow()

    private var lastInteractionTime: Long = System.currentTimeMillis()
    private val INACTIVITY_THRESHOLD_MILLIS = 10 * 60 * 1000L // 10 Minutes

    fun observe(contentId: String, userId: String) {
        lastInteractionTime = System.currentTimeMillis()

        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(60 * 1000L) // Check every 1 minute
                if (_state.value.isHandRaised && (System.currentTimeMillis() - lastInteractionTime > INACTIVITY_THRESHOLD_MILLIS)) {
                    try {
                        chat.withdrawHand(contentId, userId)
                    } catch (e: Exception) {
                        Logger.w("LiveChatVM", "Auto-withdraw failed", e)
                    }
                }
            }
        }
        viewModelScope.launch {
            chat.observeMessages(contentId)
                .catch { e -> Logger.e("LiveChatVM", "messages flow failed", e) }
                .collect { msgs -> _state.update { it.copy(messages = msgs) } }
        }
        viewModelScope.launch {
            chat.observeDoubtStatus(contentId, userId)
                .catch { e -> Logger.e("LiveChatVM", "doubt flow failed", e) }
                .collect { raised -> _state.update { it.copy(isHandRaised = raised) } }
        }
    }

    fun send(contentId: String, userId: String, text: String) {
        lastInteractionTime = System.currentTimeMillis()
        if (text.isBlank()) return
        viewModelScope.launch {
            try {
                chat.sendMessage(
                    contentId = contentId,
                    senderId = userId,
                    senderName = "Student_${userId.take(4)}",
                    text = text.trim()
                )
            } catch (e: Exception) {
                Logger.e("LiveChatVM", "send failed", e)
            }
        }
    }

    fun toggleHand(contentId: String, userId: String) {
        lastInteractionTime = System.currentTimeMillis()
        val currentlyRaised = _state.value.isHandRaised
        viewModelScope.launch {
            try {
                if (currentlyRaised) {
                    chat.withdrawHand(contentId, userId)
                } else {
                    chat.raiseHand(contentId, userId, "Student_$userId")
                }
            } catch (e: Exception) {
                Logger.e("LiveChatVM", "toggleHand failed", e)
            }
        }
    }

    fun deleteMessageSilently(messageId: String) {
        viewModelScope.launch {
            try {
                chat.deleteMessage(messageId)
            } catch (e: Exception) {
                Logger.w("LiveChatVM", "admin delete failed", e)
            }
        }
    }
}
