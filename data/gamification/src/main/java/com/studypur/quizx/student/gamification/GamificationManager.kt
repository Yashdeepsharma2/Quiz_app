package com.studypur.quizx.student.gamification

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import kotlinx.coroutines.tasks.await

/**
 * Snapshot of a user's gamification state. Mirrors the Firestore doc at
 * `gamification/{userId}`. Direct client writes to that doc are now
 * blocked by Firestore rules (server-only); see
 * [GamificationManager.checkAndUpdateStreak] which proxies through the
 * `checkAndUpdateStreak` Cloud Function.
 */
data class GamificationData(
    val userId: String = "",
    val currentStreak: Int = 0,
    val maxStreak: Int = 0,
    val totalCoins: Int = 0,
    val lastLoginTimestamp: Long = 0L,
    val badges: List<String> = emptyList()
)

/**
 * Streak math runs server-side now. The legacy implementation read +
 * wrote the doc client-side using `System.currentTimeMillis()`, which
 * let a hostile client fake any streak length by tweaking the local
 * clock or the doc directly. The Cloud Function uses the server clock
 * inside a transaction so the streak can only advance by genuine
 * once-per-UTC-day calls.
 */
object GamificationManager {

    suspend fun checkAndUpdateStreak(userId: String): GamificationData {
        return try {
            val result = FirebaseFunctions.getInstance()
                .getHttpsCallable(FirebaseConfig.Function.CHECK_AND_UPDATE_STREAK)
                .call(emptyMap<String, Any>())
                .await()
            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?>
            if (data == null) {
                GamificationData(userId = userId)
            } else {
                @Suppress("UNCHECKED_CAST")
                GamificationData(
                    userId = (data["userId"] as? String) ?: userId,
                    currentStreak = (data["currentStreak"] as? Number)?.toInt() ?: 0,
                    maxStreak = (data["maxStreak"] as? Number)?.toInt() ?: 0,
                    totalCoins = (data["totalCoins"] as? Number)?.toInt() ?: 0,
                    lastLoginTimestamp = (data["lastLoginTimestamp"] as? Number)?.toLong() ?: 0L,
                    badges = (data["badges"] as? List<String>) ?: emptyList()
                )
            }
        } catch (e: Exception) {
            Logger.e("GamificationManager", "checkAndUpdateStreak failed", e)
            // Fallback: return an empty snapshot so the UI doesn't crash if
            // the user is offline or the function is misconfigured.
            GamificationData(userId = userId)
        }
    }
}
