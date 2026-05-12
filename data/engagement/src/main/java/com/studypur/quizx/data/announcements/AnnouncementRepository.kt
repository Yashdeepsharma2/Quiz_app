package com.studypur.quizx.data.announcements

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.notification.Announcement
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface AnnouncementRepository {
    /**
     * Fetches all active announcements. Filtering by user-specific
     * targetType ("ALL" / "BATCH"-with-batchIds) happens in the VM
     * because the list of relevant batchIds is per-user.
     */
    suspend fun getAll(): List<Announcement>

    /** Creates an announcement. Owner-only via Firestore rules. */
    suspend fun create(announcement: Announcement)
}

@Singleton
class AnnouncementRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : AnnouncementRepository {

    override suspend fun getAll(): List<Announcement> =
        firestore.collection("announcements")
            .get()
            .await()
            .toObjects(Announcement::class.java)

    override suspend fun create(announcement: Announcement) {
        require(announcement.announcementId.isNotBlank()) { "announcementId required" }
        // Map-based write so `createdAt` is server-stamped instead of using
        // the model's @ServerTimestamp default. Announcements are create-only
        // (no edit flow today) so we always include the server-time sentinel.
        val payload = mapOf(
            "announcementId" to announcement.announcementId,
            "title" to announcement.title,
            "message" to announcement.message,
            "imageUrl" to announcement.imageUrl,
            "targetType" to announcement.targetType,
            "targetId" to announcement.targetId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        firestore.collection("announcements")
            .document(announcement.announcementId)
            .set(payload)
            .await()
    }
}
