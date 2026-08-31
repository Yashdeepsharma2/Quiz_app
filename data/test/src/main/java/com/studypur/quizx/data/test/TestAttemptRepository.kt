package com.studypur.quizx.data.test

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.test_engine.TestAttempt
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Test attempt CRUD.
 *
 * The flow:
 *   - StartTest (or its repository wrapper) checks for an existing
 *     IN_PROGRESS attempt for (userId, testId) and resumes it; otherwise
 *     creates a new one with `startedAt = now`.
 *   - SaveAnswer updates `answers` map as the user picks options.
 *   - SubmitTest's Cloud Function reads the attempt server-side, scores
 *     it against `questionsPrivate`, writes the result, and flips
 *     `status = SUBMITTED`.
 *
 * Note: `startedAt` is currently a Long set by the client. Migrating it
 * to a server timestamp requires changing the server scoring math, which
 * is documented in the Phase 1 Backend list as future work.
 */
interface TestAttemptRepository {
    /** Returns the most recent IN_PROGRESS attempt for (userId, testId), or null. */
    suspend fun getInProgressAttempt(userId: String, testId: String): TestAttempt?

    /** Persists a new attempt. */
    suspend fun createAttempt(attempt: TestAttempt)

    /** Patches the answers map on an existing attempt without touching status. */
    suspend fun saveAnswer(attemptId: String, questionId: String, selectedOption: String)
    suspend fun saveProgress(
        attemptId: String,
        answers: Map<String, String>,
        currentIndex: Int,
        markedForReview: Set<String>,
        questionTimeMs: Map<String, Long> = emptyMap()
    )
    suspend fun pauseAttempt(attempt: TestAttempt): TestAttempt
    suspend fun resumeAttempt(attempt: TestAttempt): TestAttempt

    /**
     * High-level "start or resume" helper. Returns an existing IN_PROGRESS
     * attempt for (userId, testId) if one exists, otherwise creates a fresh
     * attempt and returns it. This is the suspend equivalent of the legacy
     * [com.studypur.quizx.test_engine.StartTest] callback shape.
     */
    suspend fun startOrResumeAttempt(userId: String, testId: String): TestAttempt

    /** Fetches recent attempts for a specific test (useful for Creator management tools). */
    suspend fun getRecentAttemptsForTest(testId: String, limit: Int = 50): List<TestAttempt>

    /** Deletes an attempt by its ID. */
    suspend fun deleteAttempt(attemptId: String)
}

@Singleton
class TestAttemptRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : TestAttemptRepository {

    override suspend fun getInProgressAttempt(userId: String, testId: String): TestAttempt? {
        val snap = firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .whereIn(DbHelper.Field.STATUS, listOf("IN_PROGRESS", "PAUSED"))
            .orderBy("lastSavedAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(1)
            .get()
            .await()
        return snap.documents.firstOrNull()?.toObject(TestAttempt::class.java)
    }

    override suspend fun createAttempt(attempt: TestAttempt) {
        firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .document(attempt.attemptId)
            .set(attempt)
            .await()
    }

    override suspend fun saveAnswer(attemptId: String, questionId: String, selectedOption: String) {
        // Field-level update so we don't read-modify-write the whole attempt
        // doc and risk overwriting answers from a parallel save.
        firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .document(attemptId)
            .update(
                mapOf(
                    "answers.$questionId" to selectedOption,
                    "lastSavedAt" to System.currentTimeMillis()
                )
            )
            .await()
    }

    override suspend fun saveProgress(
        attemptId: String,
        answers: Map<String, String>,
        currentIndex: Int,
        markedForReview: Set<String>,
        questionTimeMs: Map<String, Long>
    ) {
        firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .document(attemptId)
            .update(
                mapOf(
                    "answers" to answers,
                    "currentIndex" to currentIndex,
                    "markedForReview" to markedForReview.toList(),
                    "questionTimeMs" to questionTimeMs,
                    "lastSavedAt" to System.currentTimeMillis()
                )
            )
            .await()
    }

    override suspend fun pauseAttempt(attempt: TestAttempt): TestAttempt {
        val now = System.currentTimeMillis()
        val paused = attempt.copy(
            status = "PAUSED",
            pausedAt = now,
            lastSavedAt = now
        )
        firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .document(attempt.attemptId)
            .update(
                mapOf(
                    "status" to paused.status,
                    "pausedAt" to paused.pausedAt,
                    "lastSavedAt" to paused.lastSavedAt
                )
            )
            .await()
        return paused
    }

    override suspend fun resumeAttempt(attempt: TestAttempt): TestAttempt {
        val now = System.currentTimeMillis()
        val pauseDelta = if (attempt.pausedAt > 0L) now - attempt.pausedAt else 0L
        val resumed = attempt.copy(
            status = "IN_PROGRESS",
            pausedAt = 0L,
            totalPausedMs = attempt.totalPausedMs + pauseDelta.coerceAtLeast(0L),
            lastSavedAt = now
        )
        firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .document(attempt.attemptId)
            .update(
                mapOf(
                    "status" to resumed.status,
                    "pausedAt" to resumed.pausedAt,
                    "totalPausedMs" to resumed.totalPausedMs,
                    "lastSavedAt" to resumed.lastSavedAt
                )
            )
            .await()
        return resumed
    }

    override suspend fun getRecentAttemptsForTest(testId: String, limit: Int): List<TestAttempt> {
        val snap = firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .orderBy("lastSavedAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(limit.toLong())
            .get()
            .await()
        return snap.documents.mapNotNull { it.toObject(TestAttempt::class.java) }
    }

    override suspend fun deleteAttempt(attemptId: String) {
        firestore.collection(DbHelper.Collection.TEST_ATTEMPTS)
            .document(attemptId)
            .delete()
            .await()
    }

    override suspend fun startOrResumeAttempt(userId: String, testId: String): TestAttempt {
        val existing = getInProgressAttempt(userId, testId)
        if (existing != null) return existing

        val newAttempt = TestAttempt(
            attemptId = java.util.UUID.randomUUID().toString(),
            userId = userId,
            testId = testId,
            status = "IN_PROGRESS",
            startedAt = System.currentTimeMillis(),
            answers = emptyMap(),
            questionTimeMs = emptyMap(),
            lastSavedAt = System.currentTimeMillis()
        )
        createAttempt(newAttempt)
        return newAttempt
    }
}
