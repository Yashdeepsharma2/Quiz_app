package com.studypur.quizx.data.reports

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.Timestamp
import com.google.firebase.functions.FirebaseFunctions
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
     * Active moderation feed (PENDING + RE_EVALUATING), capped at [limit]
     * entries and sorted by newest-first. Use [loadOlderPendingReports] to page.
     */
    suspend fun getPendingReports(
        reviewerId: String,
        isOwner: Boolean,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedQuestion>

    /** Cursor pagination for the moderation queue. */
    suspend fun loadOlderPendingReports(
        beforeReportId: String,
        reviewerId: String,
        isOwner: Boolean,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedQuestion>

    /** Status changes are routed through the trusted callable so the reporter is notified. */
    suspend fun setStatus(reportId: String, newStatus: String)

    suspend fun requestReevaluation(reportId: String)

    companion object {
        const val DEFAULT_PAGE_SIZE: Long = 50L
    }
}

@Singleton
class ReportedQuestionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : ReportedQuestionRepository {

    override suspend fun reportQuestion(
        reporterId: String,
        questionId: String,
        testId: String,
        reason: String
    ): String {
        val test = firestore.collection(DbHelper.Collection.TESTS).document(testId).get().await()
        val testOwnerId = test.getString("createdBy")
            ?: throw IllegalArgumentException("The question's test could not be found.")
        val ref = firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS).document()
        // We construct a Map rather than use the data class because we want
        // FieldValue.serverTimestamp() in the timestamp slot; the data class
        // declares Long which Firestore can't carry the sentinel through.
        val payload = mapOf(
            "reportId" to ref.id,
            "questionId" to questionId,
            "testId" to testId,
            "testOwnerId" to testOwnerId,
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
            .toReportedQuestions()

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
            .toReportedQuestions()
    }

    override suspend fun getReportsForQuestion(questionId: String): List<ReportedQuestion> =
        firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereEqualTo("questionId", questionId)
            .get()
            .await()
            .toReportedQuestions()

    override suspend fun getPendingReports(
        reviewerId: String,
        isOwner: Boolean,
        limit: Long
    ): List<ReportedQuestion> = pendingReportsQuery(reviewerId, isOwner)
        .limit(limit)
        .get()
        .await()
        .toReportedQuestions()

    override suspend fun loadOlderPendingReports(
        beforeReportId: String,
        reviewerId: String,
        isOwner: Boolean,
        limit: Long
    ): List<ReportedQuestion> {
        val boundary = firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .document(beforeReportId).get().await()
        if (!boundary.exists()) return emptyList()
        return pendingReportsQuery(reviewerId, isOwner)
            .startAfter(boundary)
            .limit(limit)
            .get()
            .await()
            .toReportedQuestions()
    }

    private fun pendingReportsQuery(reviewerId: String, isOwner: Boolean): Query {
        var query = firestore.collection(DbHelper.Collection.REPORTED_QUESTIONS)
            .whereIn("status", ACTIVE_MODERATION_STATUSES)
        if (!isOwner) query = query.whereEqualTo("testOwnerId", reviewerId)
        return query.orderBy("timestamp", Query.Direction.DESCENDING)
    }

    override suspend fun setStatus(reportId: String, newStatus: String) {
        require(newStatus in setOf("PENDING", "RE_EVALUATING", "RESOLVED", "DISMISSED")) {
            "Invalid status $newStatus"
        }
        functions.getHttpsCallable(UPDATE_REPORT_STATUS_FUNCTION)
            .call(
                mapOf(
                    "reportType" to "QUESTION",
                    "reportId" to reportId,
                    "status" to newStatus
                )
            )
            .await()
    }

    override suspend fun requestReevaluation(reportId: String) {
        setStatus(reportId, "RE_EVALUATING")
    }

    private companion object {
        const val MAX_REASON_LEN = 500
        const val UPDATE_REPORT_STATUS_FUNCTION = "updateReportStatus"
        val ACTIVE_MODERATION_STATUSES = listOf("PENDING", "RE_EVALUATING")
    }
}


/** Handles both older millisecond timestamps and server-authored Firestore Timestamps. */
private fun QuerySnapshot.toReportedQuestions(): List<ReportedQuestion> = documents.map { document ->
    ReportedQuestion(
        reportId = document.getString("reportId") ?: document.id,
        questionId = document.getString("questionId").orEmpty(),
        testId = document.getString("testId").orEmpty(),
        testOwnerId = document.getString("testOwnerId").orEmpty(),
        reporterId = document.getString("reporterId").orEmpty(),
        reason = document.getString("reason").orEmpty(),
        status = document.getString("status") ?: "PENDING",
        timestamp = reportTimestampMillis(document.get("timestamp")),
        statusUpdatedAt = reportTimestampDate(document.get("statusUpdatedAt")),
        updatedBy = document.getString("updatedBy").orEmpty()
    )
}

private fun reportTimestampMillis(value: Any?): Long = when (value) {
    is Timestamp -> value.toDate().time
    is java.util.Date -> value.time
    is Number -> value.toLong()
    else -> 0L
}

private fun reportTimestampDate(value: Any?): java.util.Date? = when (value) {
    is Timestamp -> value.toDate()
    is java.util.Date -> value
    is Number -> java.util.Date(value.toLong())
    else -> null
}
