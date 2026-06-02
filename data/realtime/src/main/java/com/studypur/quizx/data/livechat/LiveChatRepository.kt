package com.studypur.quizx.data.livechat

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.studypur.quizx.content.viewer.ChatMessage
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

interface LiveChatRepository {
    /**
     * Real-time stream of chat messages for a content (live class) ordered
     * by ascending timestamp so the UI can append-and-scroll.
     */
    fun observeMessages(contentId: String): Flow<List<ChatMessage>>

    /** Whether the caller has a pending doubt for [contentId]. */
    fun observeDoubtStatus(contentId: String, userId: String): Flow<Boolean>

    /** Posts a chat message, optionally with media. Server-stamps timestamp. */
    suspend fun sendMessage(
        contentId: String,
        senderId: String,
        senderName: String,
        text: String,
        mediaUrl: String? = null,
        mediaType: String? = null
    )

    /** Raises the caller's hand. Doc id = `${contentId}_$userId` so it's idempotent. */
    suspend fun raiseHand(contentId: String, userId: String, studentName: String)

    /** Withdraws the caller's hand. */
    suspend fun withdrawHand(contentId: String, userId: String)

    /** Marks a message as seen by appending userId to the seenBy array. */
    suspend fun markMessageAsSeen(messageId: String, userId: String)
}

@Singleton
class LiveChatRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : LiveChatRepository {

    override fun observeMessages(contentId: String): Flow<List<ChatMessage>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(CHATS)
            .whereEqualTo("contentId", contentId)
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(ChatMessage::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override fun observeDoubtStatus(contentId: String, userId: String): Flow<Boolean> = callbackFlow {
        val ref = firestore.collection(DOUBTS).document("${contentId}_$userId")
        val registration = ref.addSnapshotListener { snap, err ->
            if (err != null) { close(err); return@addSnapshotListener }
            val raised = snap?.getString("status") == "RAISED"
            trySend(raised)
        }
        awaitClose { registration.remove() }
    }

    override suspend fun sendMessage(
        contentId: String,
        senderId: String,
        senderName: String,
        text: String,
        mediaUrl: String?,
        mediaType: String?
    ) {
        val msgId = UUID.randomUUID().toString()

        val payload = mutableMapOf<String, Any>(
            "messageId" to msgId,
            "contentId" to contentId,
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to text.take(MAX_MESSAGE_CHARS),
            "timestamp" to FieldValue.serverTimestamp()
        )

        if (mediaUrl != null) {
            payload["mediaUrl"] = mediaUrl
        }
        if (mediaType != null) {
            payload["mediaType"] = mediaType
        }

        // Map-based write so timestamp is server-stamped
        firestore.collection(CHATS).document(msgId).set(payload).await()
    }

    override suspend fun raiseHand(contentId: String, userId: String, studentName: String) {
        firestore.collection(DOUBTS).document("${contentId}_$userId").set(
            mapOf(
                "contentId" to contentId,
                "studentId" to userId,
                "studentName" to studentName,
                "status" to "RAISED",
                "timestamp" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    override suspend fun withdrawHand(contentId: String, userId: String) {
        firestore.collection(DOUBTS).document("${contentId}_$userId").delete().await()
    }

    override suspend fun markMessageAsSeen(messageId: String, userId: String) {
        firestore.collection(CHATS).document(messageId)
            .update("seenBy", FieldValue.arrayUnion(userId))
            .await()
    }

    private companion object {
        const val CHATS = "chats"
        const val DOUBTS = "doubts"
        const val MAX_MESSAGE_CHARS = 500
    }
}
