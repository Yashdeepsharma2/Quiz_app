package com.studypur.quizx.data.reports

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.questions.ReportedQuestion
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface ReportedQuestionRepository {
    /**
     * Files a new report against a question. The server stamps `timestamp`
     * (we set FieldValue.serverTimestamp() to override the client default
     * on the data class). Status is forced to PENDING.
     */
    suspend fun reportQuestion(
        reporterId: String,
        questionId: String,
        testId: String,
        reason: String
    ): String

    /** Reports the calling user filed (any status), most-recent first. */
    suspend fun getReportsByUser(
        userId: String,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedQuestion>

    /** Cursor pagination for the user's filed reports. */
    suspend fun loadOlderReportsByUser(
        userId: String,
        beforeReportId: String,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedQuestion>

    /** Reports against a specific question (creator/owner moderation). */
    suspend fun getReportsForQuestion(questionId: String): List<ReportedQuestion>

    /**
     * Pending-only feed for the moderation queue, capped at [limit] entries
     * sorted by oldest-first so reviewers handle the queue in arrival order.
     * Use [loadOlderPendingReports] to page through older entries.
     */
    suspend fun getPendingReports(limit: Long = DEFAULT_PAGE_SIZE): List<ReportedQuestion>

    /** Cursor pagination for the moderation queue. */
    suspend fun loadOlderPendingReports(
        beforeReportId: String,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedQuestion>

    suspend fun setStatus(reportId: String, newStatus: String)

    suspend fun requestReevaluation(reportId: String)

    companion object {
        const val DEFAULT_PAGE_SIZE: Long = 50L
    }
}

@Singleton
class ReportedQuestionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ReportedQuestionRepository {

    override suspend fun reportQuestion(
        reporterId: String,
        questionId: String,
        testId: String,
        reason: String
    ): String {
        val ref = firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS).document()
        // We construct a Map rather than use the data class because we want
        // FieldValue.serverTimestamp() in the timestamp slot; the data class
        // declares Long which Firestore can't carry the sentinel through.
        val payload = mapOf(
            "reportId" to ref.id,
            "questionId" to questionId,
            "testId" to testId,
            "reporterId" to reporterId,
            "reason" to reason.take(MAX_REASON_LEN),
            "status" to "PENDING",
            "timestamp" to FieldValue.serverTimestamp()
        )
        ref.set(payload).await()
        return ref.id
    }

    override suspend fun getReportsByUser(
        userId: String,
        limit: Long
    ): List<ReportedQuestion> =
        firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereEqualTo("reporterId", userId)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(ReportedQuestion::class.java)

    override suspend fun loadOlderReportsByUser(
        userId: String,
        beforeReportId: String,
        limit: Long
    ): List<ReportedQuestion> {
        val boundary = firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .document(beforeReportId).get().await()
        if (!boundary.exists()) return emptyList()
        return firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereEqualTo("reporterId", userId)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .startAfter(boundary)
            .limit(limit)
            .get()
            .await()
            .toObjects(ReportedQuestion::class.java)
    }

    override suspend fun getReportsForQuestion(questionId: String): List<ReportedQuestion> =
        firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereEqualTo("questionId", questionId)
            .get()
            .await()
            .toObjects(ReportedQuestion::class.java)

    override suspend fun getPendingReports(limit: Long): List<ReportedQuestion> =
        firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereEqualTo("status", "PENDING")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(ReportedQuestion::class.java)

    override suspend fun loadOlderPendingReports(
        beforeReportId: String,
        limit: Long
    ): List<ReportedQuestion> {
        val boundary = firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .document(beforeReportId).get().await()
        if (!boundary.exists()) return emptyList()
        return firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereEqualTo("status", "PENDING")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .startAfter(boundary)
            .limit(limit)
            .get()
            .await()
            .toObjects(ReportedQuestion::class.java)
    }

    override suspend fun setStatus(reportId: String, newStatus: String) {
        require(newStatus in setOf("PENDING", "RE_EVALUATING", "RESOLVED", "DISMISSED")) {
            "Invalid status $newStatus"
        }
        firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .document(reportId)
            .update("status", newStatus)
            .await()
    }

    override suspend fun requestReevaluation(reportId: String) {
        firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .document(reportId)
            .update(
                mapOf(
                    "status" to "RE_EVALUATING",
                    "reevaluationRequestedAt" to FieldValue.serverTimestamp()
                )
            )
            .await()
    }

    private companion object {
        const val MAX_REASON_LEN = 500
    }
}
