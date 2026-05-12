package com.studypur.quizx.api.quiz

import android.content.Context
import com.studypur.quizx.common.ApiHelper
import com.studypur.quizx.test_engine.SubmitTest
import com.studypur.quizx.test_engine.TestAttempt
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Coroutine + Result wrapper around [SubmitTest.submit]. Both online (Cloud
 * Function call) and offline (Room queue) paths return the same shape — the
 * `resultId` is null for offline saves and gets filled later by the sync
 * worker.
 */
object SubmitQuizApi {

    /**
     * Submits an attempt and suspends until the Cloud Function returns OR
     * the offline persist completes. Returns `Result<String?>` where the
     * string is the server-generated resultId, or null for offline saves.
     */
    suspend fun submit(context: Context, attempt: TestAttempt): Result<String?> =
        ApiHelper.runApi("SubmitQuizApi") {
            suspendCoroutine<String?> { cont ->
                SubmitTest.submit(
                    context = context,
                    attempt = attempt,
                    onSuccess = { resultId -> cont.resume(resultId) },
                    onFailure = { e -> cont.resumeWithException(e) }
                )
            }
        }
}
