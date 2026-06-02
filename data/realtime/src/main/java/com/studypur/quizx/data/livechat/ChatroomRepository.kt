package com.studypur.quizx.data.livechat

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.studypur.quizx.content.viewer.Chatroom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

interface ChatroomRepository {
    suspend fun createRoom(name: String, roomCode: String, creatorId: String, isPrivate: Boolean): Chatroom
    suspend fun getRoomById(roomId: String): Chatroom?
    fun observeRoom(roomId: String): Flow<Chatroom?>
    suspend fun validateRoomCode(roomId: String, code: String): Boolean
    suspend fun joinPresence(roomId: String, userId: String)
    suspend fun leavePresence(roomId: String, userId: String)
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

    override fun observeRoom(roomId: String): Flow<Chatroom?> = callbackFlow {
        val registration = firestore.collection("chatrooms").document(roomId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObject(Chatroom::class.java))
            }
        awaitClose { registration.remove() }
    }

    override suspend fun validateRoomCode(roomId: String, code: String): Boolean {
        val room = getRoomById(roomId)
        return room != null && (!room.isPrivate || room.roomCode == code)
    }

    override suspend fun joinPresence(roomId: String, userId: String) {
        firestore.collection("chatrooms").document(roomId)
            .update("activeUsers", FieldValue.arrayUnion(userId))
            .await()
    }

    override suspend fun leavePresence(roomId: String, userId: String) {
        firestore.collection("chatrooms").document(roomId)
            .update("activeUsers", FieldValue.arrayRemove(userId))
            .await()
    }
}
