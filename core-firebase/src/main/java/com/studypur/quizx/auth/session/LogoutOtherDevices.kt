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
            if (success) Result.success("Other devices signed out.")
            else Result.failure(Exception("Could not sign out other devices."))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.failure(Exception("Could not sign out other devices."))
        }
    }
}
