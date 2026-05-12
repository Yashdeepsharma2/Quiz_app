package com.studypur.quizx.auth.session

import android.content.Context
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

object LogoutOtherDevices {
    suspend fun execute(context: Context): Result<String> {
        return try {
            val prefs = com.studypur.quizx.common.SecurePrefs.get(context)
            val currentSessionId = prefs.getString("session_id", null)
                ?: return Result.failure(Exception("No active session found"))

            val functions = FirebaseFunctions.getInstance()
            val data = hashMapOf(
                "sessionId" to currentSessionId
            )

            val result = functions
                .getHttpsCallable("logoutOtherDevices")
                .call(data)
                .await()

            val resultData = result.data as? Map<*, *>
            val success = resultData?.get("success") as? Boolean ?: false
            val message = resultData?.get("message") as? String ?: "Unknown response"

            if (success) {
                Result.success(message)
            } else {
                Result.failure(Exception("Failed to logout other devices: $message"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
