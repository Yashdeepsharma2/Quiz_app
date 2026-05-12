package com.studypur.quizx.student.ai

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import kotlinx.coroutines.tasks.await

/**
 * Resolves a student doubt by calling the `solveAIDoubt` Cloud Function.
 *
 * Why server-side: the Gemini API key is server-only. Bundling it in the APK
 * would let anyone with apktool extract it and abuse our quota / bill us
 * up. The Cloud Function also enforces App Check + rate limits per user.
 *
 * Returns a user-readable string. Never throws — UI shouldn't have to
 * branch on AI errors; a friendly fallback is returned instead.
 */
object AIDoubtSolver {

    suspend fun resolveDoubt(contentContext: String, userQuery: String): String {
        return try {
            val payload = mapOf(
                "contentContext" to contentContext,
                "userQuery" to userQuery
            )
            val result = FirebaseFunctions.getInstance()
                .getHttpsCallable(FirebaseConfig.Function.SOLVE_AI_DOUBT)
                .call(payload)
                .await()
            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?>
            (data?.get("text") as? String)?.takeIf { it.isNotBlank() }
                ?: "I am having trouble understanding that right now. Could you rephrase?"
        } catch (e: Exception) {
            Logger.e("AIDoubtSolver", "callable failed", e)
            "I'm sorry, my AI engine is currently offline. Please try again in a moment."
        }
    }
}
