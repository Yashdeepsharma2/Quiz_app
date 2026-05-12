package com.studypur.quizx.data.notifications

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.notification.UserNotification
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface NotificationRepository {
    fun observeForUser(userId: String, limit: Long = 50): Flow<List<UserNotification>>
    suspend fun getForUser(userId: String, limit: Long = 50): List<UserNotification>
    suspend fun markAsRead(notificationId: String)

    /**
     * Marks every unread notification for [userId] as read in a single
     * batched write. Returns the count actually flipped so the UI can
     * surface a meaningful confirmation. Capped at [batchCap] entries
     * per call to stay under Firestore's 500-op batch limit; if the
     * user somehow has more than that unread, subsequent calls drain
     * the rest.
     */
    suspend fun markAllAsRead(userId: String, batchCap: Int = MARK_ALL_BATCH_CAP): Int

    companion object {
        const val MARK_ALL_BATCH_CAP: Int = 400
    }
}

@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : NotificationRepository {

    override fun observeForUser(userId: String, limit: Long): Flow<List<UserNotification>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(DbHelper.Collection.NOTIFICATIONS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .orderBy(DbHelper.Field.CREATED_AT, Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(UserNotification::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun getForUser(userId: String, limit: Long): List<UserNotification> =
        firestore.collection(DbHelper.Collection.NOTIFICATIONS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .orderBy(DbHelper.Field.CREATED_AT, Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(UserNotification::class.java)

    override suspend fun markAsRead(notificationId: String) {
        firestore.collection(DbHelper.Collection.NOTIFICATIONS)
            .document(notificationId)
            .update("isRead", true)
            .await()
    }

    override suspend fun markAllAsRead(userId: String, batchCap: Int): Int {
        if (userId.isBlank() || batchCap <= 0) return 0
        // Pull the unread set first; firestore.rules allows the user to
        // update isRead on their own notifications, but we still need
        // the doc IDs to batch the writes.
        val snap = firestore.collection(DbHelper.Collection.NOTIFICATIONS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .whereEqualTo("isRead", false)
            .limit(batchCap.toLong())
            .get()
            .await()
        if (snap.isEmpty) return 0
        val batch = firestore.batch()
        snap.documents.forEach { doc -> batch.update(doc.reference, "isRead", true) }
        batch.commit().await()
        return snap.size()
    }
}
