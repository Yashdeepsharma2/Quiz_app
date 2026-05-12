package com.studypur.quizx.offline

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.studypur.quizx.common.Logger
import com.studypur.quizx.offline.db.AppDatabase
import com.studypur.quizx.test_engine.SubmitTest
import com.studypur.quizx.test_engine.TestAttempt
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SyncManager(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getDatabase(applicationContext).appDao()

        return try {
            val unsyncedAttempts = dao.getUnsyncedAttempts()

            for (attemptEntity in unsyncedAttempts) {
                val answersJson = JSONObject(attemptEntity.answersJson)
                val answersMap = mutableMapOf<String, String>()
                val keys = answersJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    answersMap[key] = answersJson.getString(key)
                }
                val questionTimeJson = JSONObject(attemptEntity.questionTimeMsJson)
                val questionTimeMap = mutableMapOf<String, Long>()
                val timeKeys = questionTimeJson.keys()
                while (timeKeys.hasNext()) {
                    val key = timeKeys.next()
                    questionTimeMap[key] = questionTimeJson.optLong(key, 0L)
                }

                val attempt = TestAttempt(
                    attemptId = attemptEntity.attemptId,
                    userId = attemptEntity.userId,
                    testId = attemptEntity.testId,
                    answers = answersMap,
                    questionTimeMs = questionTimeMap,
                    startedAt = attemptEntity.startedAt,
                    submittedAt = attemptEntity.submittedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    status = "SUBMITTED"
                )

                // Server scores, ranks and notifies. Idempotent on attemptId.
                SubmitTest.callSubmitFunction(attempt)
                dao.markAttemptSynced(attemptEntity.attemptId)
            }
            Result.success()
        } catch (e: Exception) {
            Logger.w("SyncManager", "sync attempt failed; WorkManager will retry", e)
            Result.retry()
        }
    }

    companion object {
        fun scheduleSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWorkRequest = PeriodicWorkRequestBuilder<SyncManager>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "OfflineSyncWork",
                ExistingPeriodicWorkPolicy.KEEP,
                syncWorkRequest
            )
        }
    }
}
