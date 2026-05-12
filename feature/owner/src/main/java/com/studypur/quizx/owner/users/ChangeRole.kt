package com.studypur.quizx.owner.users

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

object ChangeRole {
    suspend fun updateRole(targetUserId: String, newRole: String): Result<String> {
        return try {
            val functions = FirebaseFunctions.getInstance()
            val data = hashMapOf(
                "targetUserId" to targetUserId,
                "newRole" to newRole
            )

            val result = functions
                .getHttpsCallable("updateUserRole")
                .call(data)
                .await()

            val resultData = result.data as? Map<*, *>
            val success = resultData?.get("success") as? Boolean ?: false
            val message = resultData?.get("message") as? String ?: "Unknown response"

            if (success) {
                Result.success(message)
            } else {
                Result.failure(Exception("Failed to update role on backend."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
