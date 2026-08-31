package com.studypur.quizx.owner.analytics

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

data class AdminAnalytics(
    val totalUsers: Int,
    val studentCount: Int,
    val creatorCount: Int,
    val adminCount: Int,
    val newSignups: Int,
    val dailyActiveUsers: Int,
    val totalRevenue: Double,
    val recentRevenue: Double,
    val totalTestAttempts: Int,
    val recentQuizAttempts: Int,
    val totalQuizzes: Int,
    val totalBatches: Int,
    val pendingCreatorApps: Int,
    val pendingReports: Int,
    val pendingPayouts: Int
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
                val totalUsers = (data?.get("totalUsers") as? Number)?.toInt() ?: 0
                val studentCount = (data?.get("studentCount") as? Number)?.toInt() ?: 0
                val creatorCount = (data?.get("creatorCount") as? Number)?.toInt() ?: 0
                val adminCount = (data?.get("adminCount") as? Number)?.toInt() ?: 0
                val newSignups = (data?.get("newSignups") as? Number)?.toInt() ?: 0
                val dau = (data?.get("dailyActiveUsers") as? Number)?.toInt() ?: 0
                val revenue = (data?.get("totalRevenue") as? Number)?.toDouble() ?: 0.0
                val recentRevenue = (data?.get("recentRevenue") as? Number)?.toDouble() ?: 0.0
                val attempts = (data?.get("totalTestAttempts") as? Number)?.toInt() ?: 0
                val recentAttempts = (data?.get("recentQuizAttempts") as? Number)?.toInt() ?: 0
                val totalQuizzes = (data?.get("totalQuizzes") as? Number)?.toInt() ?: 0
                val totalBatches = (data?.get("totalBatches") as? Number)?.toInt() ?: 0
                val pendingApps = (data?.get("pendingCreatorApps") as? Number)?.toInt() ?: 0
                val pendingReports = (data?.get("pendingReports") as? Number)?.toInt() ?: 0
                val pendingPayouts = (data?.get("pendingPayouts") as? Number)?.toInt() ?: 0

                Result.success(AdminAnalytics(
                    totalUsers, studentCount, creatorCount, adminCount, newSignups,
                    dau, revenue, recentRevenue, attempts, recentAttempts,
                    totalQuizzes, totalBatches, pendingApps, pendingReports, pendingPayouts
                ))
            } else {
                Result.failure(Exception("Failed to fetch analytics from backend."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
