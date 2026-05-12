package com.studypur.quizx.common

import com.google.firebase.FirebaseException
import com.google.firebase.functions.FirebaseFunctionsException

/**
 * Helpers for converting between throwing suspend blocks and Kotlin's
 * [Result] type, with consistent logging on failure.
 *
 * Use [runApi] when calling out to Firebase / network and you want a
 * `Result<T>` returned to your ViewModel layer. The helper logs the
 * exception via [Logger] so feature code doesn't have to.
 */
object ApiHelper {

    /**
     * Executes [block] and wraps its return value or thrown exception in a
     * [Result]. The [tag] is used for the Crashlytics breadcrumb prefix.
     */
    suspend inline fun <T> runApi(tag: String, block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: Exception) {
        Logger.e(tag, "API call failed", e)
        Result.failure(e)
    }

    /**
     * Returns a user-readable message for a Firebase exception, falling back
     * to the raw message for non-Firebase exceptions. Useful for surfacing
     * Cloud Function HttpsError codes back to UI.
     */
    fun userMessage(e: Throwable?): String = when (e) {
        null -> "Unknown error"
        is FirebaseFunctionsException -> e.message?.takeIf { it.isNotBlank() }
            ?: "Server error: ${e.code.name}"
        is FirebaseException -> e.message?.takeIf { it.isNotBlank() }
            ?: "Firebase error"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "Unexpected error"
    }
}
