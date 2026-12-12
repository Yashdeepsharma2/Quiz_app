package com.studypur.quizx.test_engine

import com.studypur.quizx.data.test.TestAttemptRepository
import com.studypur.quizx.offline.db.AppDao
import com.studypur.quizx.offline.db.TestAttemptEntity
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

class AttemptStore(private val dao: AppDao, private val remote: TestAttemptRepository) {
    suspend fun start(userId: String, testId: String, online: Boolean): TestAttempt {
        val local = dao.getLocalInProgressAttempt(userId, testId)?.toAttempt()
        val attempt = when {
            local != null -> local
            online -> remote.startOrResumeAttempt(userId, testId).also {
                check(dao.findAttempt(userId, it.attemptId)?.status != "SUBMITTED") {
                    "Previous submission is still syncing"
                }
            }
            else -> TestAttempt(attemptId = "offline_${UUID.randomUUID()}", userId = userId, testId = testId)
        }
        dao.saveDraft(attempt.toRow())
        return attempt
    }
}

fun TestAttempt.toRow() = TestAttemptEntity(
    attemptId = attemptId, testId = testId, userId = userId, startedAt = startedAt,
    submittedAt = submittedAt, status = status, currentIndex = currentIndex,
    answersJson = JSONObject(answers).toString(), markedForReviewJson = JSONArray(markedForReview).toString(),
    questionTimeMsJson = JSONObject(questionTimeMs).toString(), pausedAt = pausedAt,
    totalPausedMs = totalPausedMs, lastSavedAt = lastSavedAt, isSynced = false
)

fun TestAttemptEntity.toAttempt(): TestAttempt {
    val answerMap = JSONObject(answersJson)
    val times = JSONObject(questionTimeMsJson)
    val marked = JSONArray(markedForReviewJson)
    return TestAttempt(
        attemptId = attemptId, testId = testId, userId = userId, startedAt = startedAt,
        submittedAt = submittedAt, status = status, currentIndex = currentIndex,
        answers = answerMap.keys().asSequence().associateWith { answerMap.getString(it) },
        markedForReview = List(marked.length()) { marked.getString(it) },
        questionTimeMs = times.keys().asSequence().associateWith { times.getLong(it) },
        pausedAt = pausedAt, totalPausedMs = totalPausedMs, lastSavedAt = lastSavedAt
    )
}
