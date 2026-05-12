package com.studypur.quizx.owner.analytics

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

data class AdminAnalytics(
    val dailyActiveUsers: Int,
    val totalRevenue: Double,
    val totalTestAttempts: Int
)

object GetAdminAnalytics {
    suspend fun fetch(): Result<AdminAnalytics> {
        return try {
            val functions = FirebaseFunctions.getInstance()
            val result = functions
                .getHttpsCallable("getAdminAnalytics")
                .call()
                .await()

            val resultData = result.data as? Map<*, *>
            val success = resultData?.get("success") as? Boolean ?: false

            if (success) {
                val data = resultData?.get("data") as? Map<*, *>
                val dau = (data?.get("dailyActiveUsers") as? Number)?.toInt() ?: 0
                val revenue = (data?.get("totalRevenue") as? Number)?.toDouble() ?: 0.0
                val attempts = (data?.get("totalTestAttempts") as? Number)?.toInt() ?: 0

                Result.success(AdminAnalytics(dau, revenue, attempts))
            } else {
                Result.failure(Exception("Failed to fetch analytics from backend."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
