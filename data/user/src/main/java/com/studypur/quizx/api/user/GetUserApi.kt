package com.studypur.quizx.api.user

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.auth.session.UserRole
import kotlinx.coroutines.tasks.await

data class User(
    val userId: String = "",
    val phone: String = "",
    val email: String = "",
    val role: String = UserRole.STUDENT.name,
    val isCreatorApproved: Boolean = false,
    /**
     * Indexed referral code — first 6 chars of the userId, uppercased.
     * Stamped at user-creation time so the `claimReferralBonus` Cloud
     * Function can do an O(1) `whereEqualTo("referralCode", code)`
     * lookup instead of scanning the users collection.
     */
    val referralCode: String = "",
    /**
     * User-chosen handle displayed in battles, live sessions, and the
     * leaderboard. Defaults to empty so legacy accounts keep showing
     * the userId-take(8) fallback already used in those screens.
     * Edited from EditProfileScreen.
     */
    val displayName: String = "",
    /**
     * Storage URL for the user's profile picture. Empty = use default
     * avatar. Uploaded via Firebase Storage at `avatars/{userId}.jpg`;
     * the URL is the result of `getDownloadUrl()` on that ref.
     */
    val avatarUrl: String = "",
    val isBlocked: Boolean = false,
    val deleted: Boolean = false,
    val favouriteCategories: List<String> = emptyList()
) {
    val roleEnum: UserRole get() = UserRole.parse(role)

    companion object {
        /** Computes the referral code for a given userId. */
        fun referralCodeFor(userId: String): String =
            userId.take(6).uppercase()
    }
}

object GetUserApi {
    suspend fun getUser(userId: String): User? {
        val db = FirebaseFirestore.getInstance()
        return try {
            val document = db.collection("users").document(userId).get().await()
            if (document.exists()) {
                document.toObject(User::class.java)
            } else {
                null
            }
        } catch (e: Exception) {
            com.studypur.quizx.common.Logger.e("GetUserApi", "fetch failed", e)
            null
        }
    }
}
