package com.studypur.quizx.content.viewer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.storage.FirebaseStorage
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
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class ChatroomUiState(
    val hasJoined: Boolean = false,
    val room: Chatroom? = null,
    val joinError: String? = null,
    val isJoining: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val isSendingMedia: Boolean = false,
    val uploadProgress: Float? = null,
    val uploadError: String? = null
)

@HiltViewModel
class ChatroomViewModel @Inject constructor(
    private val chatroomRepository: ChatroomRepository,
    private val liveChatRepository: LiveChatRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ChatroomUiState())
    val state: StateFlow<ChatroomUiState> = _state.asStateFlow()

    private val storage = FirebaseStorage.getInstance()

    fun joinRoom(roomId: String, roomCode: String, userId: String) {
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

                // Join presence
                chatroomRepository.joinPresence(roomId, userId)

                _state.update { it.copy(isJoining = false, hasJoined = true, room = room) }

                // Observe real-time room updates (for active users count)
                launch {
                    chatroomRepository.observeRoom(roomId).collect { updatedRoom ->
                        if (updatedRoom != null) {
                            _state.update { it.copy(room = updatedRoom) }
                        }
                    }
                }

                observeMessages(roomId, userId)
            } catch (e: Exception) {
                Logger.e("ChatroomVM", "join failed", e)
                _state.update { it.copy(isJoining = false, joinError = e.message) }
            }
        }
    }

    fun leaveRoom(roomId: String, userId: String) {
        viewModelScope.launch {
            try {
                chatroomRepository.leavePresence(roomId, userId)
            } catch (e: Exception) {
                Logger.e("ChatroomVM", "leave presence failed", e)
            }
        }
    }

    private fun observeMessages(roomId: String, userId: String) {
        viewModelScope.launch {
            liveChatRepository.observeMessages(roomId)
                .catch { e -> Logger.e("ChatroomVM", "messages flow failed", e) }
                .collect { msgs ->
                    _state.update { it.copy(messages = msgs) }

                    // Mark unseen messages as seen
                    msgs.forEach { msg ->
                        if (!msg.seenBy.contains(userId) && msg.senderId != userId) {
                            try {
                                liveChatRepository.markMessageAsSeen(msg.messageId, userId)
                            } catch (e: Exception) {
                                Logger.w("ChatroomVM", "failed to mark seen: ${msg.messageId}", e)
                            }
                        }
                    }
                }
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

    fun uploadAndSendMedia(roomId: String, userId: String, userName: String, uri: Uri, mediaType: String) {
        viewModelScope.launch {
            _state.update { it.copy(isSendingMedia = true, uploadProgress = 0f, uploadError = null) }
            val fileName = UUID.randomUUID().toString()
            val ref = storage.reference.child("chatrooms/$roomId/$userId/$fileName")

            try {
                val uploadTask = ref.putFile(uri)

                uploadTask.addOnProgressListener { snapshot ->
                    val progress = (100.0 * snapshot.bytesTransferred) / snapshot.totalByteCount
                    _state.update { it.copy(uploadProgress = progress.toFloat() / 100f) }
                }

                uploadTask.await()
                val downloadUrl = ref.downloadUrl.await().toString()

                sendMessage(roomId, userId, userName, "", downloadUrl, mediaType)
                _state.update { it.copy(isSendingMedia = false, uploadProgress = null) }
            } catch (e: Exception) {
                Logger.e("ChatroomVM", "Media upload failed", e)
                _state.update { it.copy(isSendingMedia = false, uploadProgress = null, uploadError = e.message) }
            }
        }
    }
}
