package com.studypur.quizx.test_engine

import android.content.Context
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.offline.db.AppDatabase
import com.studypur.quizx.offline.db.TestAttemptEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

object SubmitTest {
    /**
     * Submits a test attempt. Online: invokes the `submitTestAttempt` Cloud Function which
     * scores the attempt, writes the result, awards badges, and updates ranks server-side.
     * Offline: persists the attempt to Room and lets `SyncManager` upload it later.
     *
     * Callbacks run on the main thread. The resultId is null for offline saves.
     *
     * Submission must outlive the calling Activity (the user can close the
     * app while the network call is in flight) so we launch on [AppScope]
     * — a SupervisorJob-backed scope that stays alive for the process. The
     * legacy `CoroutineScope(Dispatchers.IO)` ad-hoc scope leaked: it had
     * no parent, so cancellation was impossible and the JobImpl reference
     * never got cleaned up.
     */
    fun submit(
        context: Context,
        attempt: TestAttempt,
        onSuccess: (resultId: String?) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        val submittedAt = System.currentTimeMillis()
        val finalAttempt = attempt.copy(status = "SUBMITTED", submittedAt = submittedAt)

        if (NetworkUtils.isNetworkAvailable(context)) {
            AppScope.launch(Dispatchers.IO) {
                try {
                    val resultId = callSubmitFunction(finalAttempt)
                    withContext(Dispatchers.Main) { onSuccess(resultId) }
                } catch (e: Exception) {
                    Logger.e("SubmitTest", "submit test failed", e)
                    withContext(Dispatchers.Main) { onFailure(e) }
                }
            }
        } else {
            AppScope.launch(Dispatchers.IO) {
                try {
                    persistOfflineAttempt(context, finalAttempt)
                    withContext(Dispatchers.Main) { onSuccess(null) }
                } catch (e: Exception) {
                    Logger.e("SubmitTest", "submit test failed", e)
                    withContext(Dispatchers.Main) { onFailure(e) }
                }
            }
        }
    }

    /**
     * Used by [submit] and by [com.studypur.quizx.offline.SyncManager] when flushing
     * offline attempts. Returns the server-generated resultId on success.
     */
    suspend fun callSubmitFunction(attempt: TestAttempt): String? {
        val payload = hashMapOf(
            "attemptId" to attempt.attemptId,
            "testId" to attempt.testId,
            "answers" to attempt.answers,
            "startedAt" to attempt.startedAt,
            "submittedAt" to attempt.submittedAt,
            "questionTimeMs" to attempt.questionTimeMs,
            "totalPausedMs" to attempt.totalPausedMs
        )
        // Trace the round-trip so the dashboard's grading-latency
        // metric stays visible. Attribute `answers_count` lets us
        // bucket performance by test size in the Firebase Console.
        return com.studypur.quizx.common.PerfTracer.time(
            name = com.studypur.quizx.common.PerfTracer.Names.QUIZ_SUBMIT,
            attributes = mapOf("answers_count" to attempt.answers.size.toString())
        ) {
            val callResult = FirebaseFunctions.getInstance()
                .getHttpsCallable("submitTestAttempt")
                .call(payload)
                .await()
            val data = callResult.data as? Map<*, *>
            data?.get("resultId") as? String
        }
    }

    private suspend fun persistOfflineAttempt(context: Context, attempt: TestAttempt) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val answersJson = JSONObject(attempt.answers as Map<*, *>).toString()
        val questionTimeJson = JSONObject(attempt.questionTimeMs as Map<*, *>).toString()
        val entity = TestAttemptEntity(
            attemptId = attempt.attemptId,
            testId = attempt.testId,
            userId = attempt.userId,
            startedAt = attempt.startedAt,
            submittedAt = attempt.submittedAt,
            answersJson = answersJson,
            currentIndex = attempt.currentIndex,
            markedForReviewJson = org.json.JSONArray(attempt.markedForReview).toString(),
            questionTimeMsJson = questionTimeJson,
            status = attempt.status,
            isSynced = false
        )
        dao.insertTestAttempt(entity)
    }
}
