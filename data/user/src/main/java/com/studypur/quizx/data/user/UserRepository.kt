package com.studypur.quizx.data.user

import android.net.Uri
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.studypur.quizx.api.user.User
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface UserRepository {
    suspend fun getUser(userId: String): User?

    /**
     * Recent users for the owner directory. No server-side pagination
     * yet — at platform scale switch to a search index (Algolia /
     * Typesense) and remove this read.
     */
    suspend fun listRecent(limit: Long = 200): List<User>

    /**
     * Updates the user's chosen display name. Server caps at
     * [MAX_DISPLAY_NAME_LEN]; clients should also enforce this for
     * snappy UI feedback.
     */
    suspend fun updateDisplayName(userId: String, displayName: String)

    /**
     * Stamps `avatarUrl` on the user's profile doc. Typically called
     * AFTER [uploadAvatar] returns the storage URL.
     */
    suspend fun updateAvatarUrl(userId: String, avatarUrl: String)

    /**
     * Uploads a local image [Uri] to `avatars/{userId}.jpg` in Cloud
     * Storage, then writes the resulting download URL onto the user
     * doc. Returns the URL so the caller can update local UI without
     * waiting on the snapshot listener.
     *
     * Storage rules (see storage.rules) restrict writes to the user's
     * own slot and cap size at 5 MB.
     */
    suspend fun uploadAvatar(userId: String, imageUri: Uri): String

    companion object {
        const val MAX_DISPLAY_NAME_LEN: Int = 32
    }
}

@Singleton
class UserRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val storage: FirebaseStorage
) : UserRepository {
    override suspend fun getUser(userId: String): User? {
        val doc = firestore.collection("users").document(userId).get().await()
        return if (doc.exists()) doc.toObject(User::class.java) else null
    }

    override suspend fun listRecent(limit: Long): List<User> =
        firestore.collection("users")
            .limit(limit)
            .get()
            .await()
            .toObjects(User::class.java)

    override suspend fun updateDisplayName(userId: String, displayName: String) {
        val safe = displayName.trim().take(UserRepository.MAX_DISPLAY_NAME_LEN)
        firestore.collection("users").document(userId)
            .update("displayName", safe)
            .await()
    }

    override suspend fun updateAvatarUrl(userId: String, avatarUrl: String) {
        firestore.collection("users").document(userId)
            .update("avatarUrl", avatarUrl)
            .await()
    }

    override suspend fun uploadAvatar(userId: String, imageUri: Uri): String {
        // Trace the entire upload-and-stamp round-trip so the
        // dashboard surfaces slow-network avatar uploads (>5s) as a
        // distinct metric instead of folding them into generic
        // network-request latency.
        return com.studypur.quizx.common.PerfTracer.time(
            name = com.studypur.quizx.common.PerfTracer.Names.AVATAR_UPLOAD
        ) {
            val ref = storage.reference.child("avatars/$userId.jpg")
            ref.putFile(imageUri).await()
            val url = ref.downloadUrl.await().toString()
            // Stamp on the user doc as a single round-trip after the
            // upload completes, so the caller doesn't have to coordinate
            // two writes.
            updateAvatarUrl(userId, url)
            url
        }
    }
}
