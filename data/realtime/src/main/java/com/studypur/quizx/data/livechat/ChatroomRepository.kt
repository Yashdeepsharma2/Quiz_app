package com.studypur.quizx.data.livechat

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.content.viewer.Chatroom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import java.util.UUID

interface ChatroomRepository {
    suspend fun createRoom(name: String, roomCode: String, creatorId: String, isPrivate: Boolean): Chatroom
    suspend fun getRoomById(roomId: String): Chatroom?
    suspend fun validateRoomCode(roomId: String, code: String): Boolean
}

@Singleton
class ChatroomRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ChatroomRepository {

    override suspend fun createRoom(name: String, roomCode: String, creatorId: String, isPrivate: Boolean): Chatroom {
        val roomId = UUID.randomUUID().toString()
        val room = Chatroom(
            roomId = roomId,
            name = name,
            roomCode = roomCode,
            creatorId = creatorId,
            isPrivate = isPrivate,
            timestamp = System.currentTimeMillis()
        )
        firestore.collection("chatrooms").document(roomId).set(room).await()
        return room
    }

    override suspend fun getRoomById(roomId: String): Chatroom? {
        val doc = firestore.collection("chatrooms").document(roomId).get().await()
        return if (doc.exists()) doc.toObject(Chatroom::class.java) else null
    }

    override suspend fun validateRoomCode(roomId: String, code: String): Boolean {
        val room = getRoomById(roomId)
        return room != null && (!room.isPrivate || room.roomCode == code)
    }
}
