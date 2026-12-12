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
import com.studypur.quizx.test_engine.toAttempt
import java.util.concurrent.TimeUnit

class SyncManager(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getDatabase(applicationContext).appDao()

        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()
        var retry = false
        for (row in dao.getUnsyncedAttempts(uid)) {
            try {
                requireNotNull(SubmitTest.callSubmitFunction(row.toAttempt()))
                dao.markAttemptSynced(row.attemptId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w("SyncManager", "Submission pending; continuing queue", e)
                retry = true
            }
        }
        return if (retry) Result.retry() else Result.success()
    }

    companion object {
        fun syncNow(context: Context) {
            val request = androidx.work.OneTimeWorkRequestBuilder<SyncManager>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "QuizSubmissionSync", androidx.work.ExistingWorkPolicy.KEEP, request
            )
        }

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
