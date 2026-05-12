package com.studypur.quizx.data.creatorrequests

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

data class CreatorApplication(
    val userId: String,
    val displayName: String,
    val subjects: String,
    val experience: String,
    val portfolioUrl: String,
    val bio: String
)

interface CreatorRequestRepository {
    /** True if the user already has an open creator-application request. */
    suspend fun hasPendingRequest(userId: String): Boolean

    /** Files a new PENDING creator-application request. Server-stamps timestamp. */
    suspend fun submitRequest(application: CreatorApplication): String
}

@Singleton
class CreatorRequestRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : CreatorRequestRepository {

    override suspend fun hasPendingRequest(userId: String): Boolean =
        firestore.collection(COLLECTION)
            .whereEqualTo("userId", userId)
            .whereEqualTo("status", "PENDING")
            .limit(1)
            .get()
            .await()
            .isEmpty.not()

    override suspend fun submitRequest(application: CreatorApplication): String {
        val ref = firestore.collection(COLLECTION).document()
        // Map-based write so we can stamp createdAt server-side; rules
        // already require it equal request.time.
        ref.set(
            mapOf(
                "requestId" to ref.id,
                "userId" to application.userId,
                "displayName" to application.displayName,
                "subjects" to application.subjects,
                "experience" to application.experience,
                "portfolioUrl" to application.portfolioUrl,
                "bio" to application.bio,
                "status" to "PENDING",
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        return ref.id
    }

    private companion object {
        const val COLLECTION = "creatorRequests"
    }
}
