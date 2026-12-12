package com.studypur.quizx.test_engine

import android.content.Context
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.offline.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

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
        val extraPause = if (attempt.status == "PAUSED" && attempt.pausedAt > 0)
            (submittedAt - attempt.pausedAt).coerceAtLeast(0) else 0L
        val finalAttempt = attempt.copy(status = "SUBMITTED", submittedAt = submittedAt,
            totalPausedMs = attempt.totalPausedMs + extraPause, pausedAt = 0L)

        AppScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.getDatabase(context).appDao()
            try {
                // Persist before contacting the server: a process death or lost response
                // must never lose the final answers. The worker replays the same ID.
                dao.insertTestAttempt(finalAttempt.toRow())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onFailure(e) }
                return@launch
            }
            val resultId = try {
                if (!NetworkUtils.isNetworkAvailable(context)) null else {
                    val id = requireNotNull(callSubmitFunction(finalAttempt))
                    dao.markAttemptSynced(attempt.attemptId)
                    id
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w("SubmitTest", "Submission queued for retry", e)
                null
            }
            withContext(Dispatchers.Main) { onSuccess(resultId) }
        }
    }

    /**
     * Used by [submit] and by [com.studypur.quizx.offline.SyncManager] when flushing
     * offline attempts. Returns the server-generated resultId on success.
     */
    suspend fun callSubmitFunction(attempt: TestAttempt): String? {
        check(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid == attempt.userId)
        val payload = hashMapOf(
            "userId" to attempt.userId,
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
}
