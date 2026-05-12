package com.studypur.quizx.test_engine

import android.content.Context
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.offline.db.AppDatabase
import com.studypur.quizx.offline.db.TestAttemptEntity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.studypur.quizx.data.test.TestAttemptRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Thin facade over [TestAttemptRepository] that keeps the legacy callback
 * API alive for screens that haven't migrated to ViewModels yet (currently
 * just [com.studypur.quizx.student.quiz.TakeQuiz]).
 *
 * The previous implementation chained `addOnSuccessListener` callbacks
 * across two queries (`whereEqualTo("IN_PROGRESS").get()` then
 * `set(attempt)`). That nested-callback shape is exactly what suspend was
 * designed to replace; under the hood we now do a single
 * `repo.startOrResumeAttempt` suspending call. When TakeQuiz migrates to a
 * VM, this object can be deleted.
 */
object StartTest {

    /**
     * Hilt entry-point so we can pull the repository from a non-injectable
     * `object` context. Existing callers (`TakeQuiz`) pass a Context anyway.
     */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface StartTestEntryPoint {
        fun testAttemptRepository(): TestAttemptRepository
    }

    fun initializeAttempt(
        context: Context,
        testId: String,
        onSuccess: (TestAttempt) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        val userId = GetSession.getUserId(context)
        if (userId == null) {
            onFailure(Exception("User not logged in"))
            return
        }

        if (!NetworkUtils.isNetworkAvailable(context)) {
            // Offline fallback: persist a local-only attempt to Room and let
            // SyncManager flush it when the network returns.
            AppScope.launch(Dispatchers.IO) {
                try {
                    val attemptId = UUID.randomUUID().toString()
                    val attempt = TestAttempt(
                        attemptId = attemptId,
                        userId = userId,
                        testId = testId,
                        status = "IN_PROGRESS",
                        startedAt = System.currentTimeMillis(),
                        answers = emptyMap()
                    )
                    val entity = TestAttemptEntity(
                        attemptId = attemptId,
                        testId = testId,
                        userId = userId,
                        startedAt = attempt.startedAt,
                        answersJson = "{}",
                        isSynced = false
                    )
                    AppDatabase.getDatabase(context).appDao().insertTestAttempt(entity)
                    withContext(Dispatchers.Main) { onSuccess(attempt) }
                } catch (e: Exception) {
                    Logger.e("StartTest", "offline insert failed", e)
                    withContext(Dispatchers.Main) { onFailure(e) }
                }
            }
            return
        }

        // Online path: delegate to repository. The repository itself does the
        // resume-or-create logic in a single round-trip path.
        val repo = EntryPointAccessors
            .fromApplication(context.applicationContext, StartTestEntryPoint::class.java)
            .testAttemptRepository()

        AppScope.launch(Dispatchers.IO) {
            try {
                val attempt = repo.startOrResumeAttempt(userId, testId)
                withContext(Dispatchers.Main) { onSuccess(attempt) }
            } catch (e: Exception) {
                Logger.e("StartTest", "start test failed", e)
                withContext(Dispatchers.Main) { onFailure(e) }
            }
        }
    }
}
