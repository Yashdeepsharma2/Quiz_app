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

    fun observe(contentId: String, userId: String) {
        viewModelScope.launch {
            chat.observeMessages(contentId)
                .catch { e -> Logger.e("LiveChatVM", "messages flow failed", e) }
                .collect { msgs ->
                    _state.update { it.copy(messages = msgs) }
                }
        }

        // Timer to periodically hide and trigger deletion of expired messages dynamically
        viewModelScope.launch {
            while(true) {
                kotlinx.coroutines.delay(5000L) // Check every 5 seconds
                val currentMessages = _state.value.messages
                if (currentMessages.isEmpty()) continue

                val currentTime = System.currentTimeMillis()
                var listChanged = false
                val validMessages = currentMessages.filter { msg ->
                    if (msg.expiresAt != null && currentTime > msg.expiresAt) {
                        listChanged = true
                        // To avoid thundering herd, only the sender triggers the deletion
                        if (msg.senderId == userId) {
                            deleteMessageSilently(msg.messageId)
                        }
                        false
                    } else {
                        true
                    }
                }

                if (listChanged) {
                    _state.update { it.copy(messages = validMessages) }
                }
            }
        }

        viewModelScope.launch {
            chat.observeDoubtStatus(contentId, userId)
                .catch { e -> Logger.e("LiveChatVM", "doubt flow failed", e) }
                .collect { raised -> _state.update { it.copy(isHandRaised = raised) } }
        }
    }

    private fun deleteMessageSilently(messageId: String) {
        viewModelScope.launch {
            try {
                chat.deleteMessage(messageId)
            } catch (e: Exception) {
                Logger.w("LiveChatVM", "cleanup delete failed", e)
            }
        }
    }

    fun send(contentId: String, userId: String, text: String, expiryDurationMillis: Long? = null) {
        if (text.isBlank()) return
        viewModelScope.launch {
            try {
                chat.sendMessage(
                    contentId = contentId,
                    senderId = userId,
                    senderName = "Student_${userId.take(4)}",
                    text = text.trim(),
                    expiresAt = expiryDurationMillis?.let { System.currentTimeMillis() + it }
                )
            } catch (e: Exception) {
                Logger.e("LiveChatVM", "send failed", e)
            }
        }
    }

    fun toggleHand(contentId: String, userId: String) {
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
}
