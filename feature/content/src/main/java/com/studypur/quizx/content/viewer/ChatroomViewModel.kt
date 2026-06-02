package com.studypur.quizx.content.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.livechat.ChatroomRepository
import com.studypur.quizx.data.livechat.LiveChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatroomUiState(
    val hasJoined: Boolean = false,
    val room: Chatroom? = null,
    val joinError: String? = null,
    val isJoining: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val isSendingMedia: Boolean = false
)

@HiltViewModel
class ChatroomViewModel @Inject constructor(
    private val chatroomRepository: ChatroomRepository,
    private val liveChatRepository: LiveChatRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ChatroomUiState())
    val state: StateFlow<ChatroomUiState> = _state.asStateFlow()

    fun joinRoom(roomId: String, roomCode: String) {
        viewModelScope.launch {
            _state.update { it.copy(isJoining = true, joinError = null) }
            try {
                val room = chatroomRepository.getRoomById(roomId)
                if (room == null) {
                    _state.update { it.copy(isJoining = false, joinError = "Room not found") }
                    return@launch
                }
                if (room.isPrivate && room.roomCode != roomCode) {
                    _state.update { it.copy(isJoining = false, joinError = "Invalid room code") }
                    return@launch
                }

                _state.update { it.copy(isJoining = false, hasJoined = true, room = room) }
                observeMessages(roomId)
            } catch (e: Exception) {
                Logger.e("ChatroomVM", "join failed", e)
                _state.update { it.copy(isJoining = false, joinError = e.message) }
            }
        }
    }

    private fun observeMessages(roomId: String) {
        viewModelScope.launch {
            liveChatRepository.observeMessages(roomId)
                .catch { e -> Logger.e("ChatroomVM", "messages flow failed", e) }
                .collect { msgs -> _state.update { it.copy(messages = msgs) } }
        }
    }

    fun sendMessage(roomId: String, userId: String, userName: String, text: String, mediaUrl: String? = null, mediaType: String? = null) {
        if (text.isBlank() && mediaUrl == null) return

        viewModelScope.launch {
            try {
                liveChatRepository.sendMessage(
                    contentId = roomId,
                    senderId = userId,
                    senderName = userName,
                    text = text.trim(),
                    mediaUrl = mediaUrl,
                    mediaType = mediaType
                )
            } catch (e: Exception) {
                Logger.e("ChatroomVM", "send failed", e)
            }
        }
    }
}
