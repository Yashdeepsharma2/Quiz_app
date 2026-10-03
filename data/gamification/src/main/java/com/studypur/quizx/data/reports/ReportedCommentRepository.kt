package com.studypur.quizx.data.reports

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.Timestamp
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.creator.questions.ReportedComment
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface ReportedCommentRepository {
    suspend fun reportComment(
        reporterId: String,
        commentId: String,
        questionId: String,
        reason: String
    ): String

    /** Reports filed by a student, including their current moderation status. */
    suspend fun getReportsByUser(userId: String, limit: Long = DEFAULT_PAGE_SIZE): List<ReportedComment>

    suspend fun getPendingReports(
        reviewerId: String,
        isOwner: Boolean,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedComment>

    suspend fun loadOlderPendingReports(
        beforeReportId: String,
        reviewerId: String,
        isOwner: Boolean,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ReportedComment>

    /** Status changes go through Cloud Functions so they are authorized and notified. */
    suspend fun setStatus(reportId: String, newStatus: String)

    companion object {
        const val DEFAULT_PAGE_SIZE: Long = 50L
    }
}

@Singleton
class ReportedCommentRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : ReportedCommentRepository {

    override suspend fun reportComment(
        reporterId: String,
        commentId: String,
        questionId: String,
        reason: String
    ): String {
        val question = firestore.collection(QUESTIONS_COLLECTION).document(questionId).get().await()
        val testId = question.getString("testId")
            ?: throw IllegalArgumentException("The reported question could not be found.")
        val test = firestore.collection(TESTS_COLLECTION).document(testId).get().await()
        val testOwnerId = test.getString("createdBy")
            ?: throw IllegalArgumentException("The question's test could not be found.")

        val ref = firestore.collection(REPORTED_COMMENTS_COLLECTION).document()
        val payload = mapOf(
            "reportId" to ref.id,
            "commentId" to commentId,
            "questionId" to questionId,
            "testId" to testId,
            "testOwnerId" to testOwnerId,
            "reporterId" to reporterId,
            "reason" to reason.trim().take(MAX_REASON_LENGTH),
            "status" to "PENDING",
            "timestamp" to FieldValue.serverTimestamp()
        )
        ref.set(payload).await()
        return ref.id
    }

    override suspend fun getReportsByUser(userId: String, limit: Long): List<ReportedComment> =
        firestore.collection(REPORTED_COMMENTS_COLLECTION)
            .whereEqualTo("reporterId", userId)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toReportedComments()

    override suspend fun getPendingReports(
        reviewerId: String,
        isOwner: Boolean,
        limit: Long
    ): List<ReportedComment> = pendingReportsQuery(reviewerId, isOwner)
        .limit(limit)
        .get()
        .await()
        .toReportedComments()

    override suspend fun loadOlderPendingReports(
        beforeReportId: String,
        reviewerId: String,
        isOwner: Boolean,
        limit: Long
    ): List<ReportedComment> {
        val boundary = firestore.collection(REPORTED_COMMENTS_COLLECTION)
            .document(beforeReportId)
            .get()
            .await()
        if (!boundary.exists()) return emptyList()

        return pendingReportsQuery(reviewerId, isOwner)
            .startAfter(boundary)
            .limit(limit)
            .get()
            .await()
            .toReportedComments()
    }

    private fun pendingReportsQuery(reviewerId: String, isOwner: Boolean): Query {
        var query = firestore.collection(REPORTED_COMMENTS_COLLECTION)
            .whereEqualTo("status", "PENDING")
        if (!isOwner) query = query.whereEqualTo("testOwnerId", reviewerId)
        return query.orderBy("timestamp", Query.Direction.DESCENDING)
    }

    override suspend fun setStatus(reportId: String, newStatus: String) {
        require(newStatus in setOf("PENDING", "RESOLVED", "DISMISSED")) {
            "Invalid status $newStatus"
        }
        functions.getHttpsCallable(UPDATE_REPORT_STATUS_FUNCTION)
            .call(
                mapOf(
                    "reportType" to "COMMENT",
                    "reportId" to reportId,
                    "status" to newStatus
                )
            )
            .await()
    }

    private companion object {
        const val REPORTED_COMMENTS_COLLECTION = "reportedComments"
        const val QUESTIONS_COLLECTION = "questions"
        const val TESTS_COLLECTION = "tests"
        const val UPDATE_REPORT_STATUS_FUNCTION = "updateReportStatus"
        const val MAX_REASON_LENGTH = 500
    }
}


/** Handles legacy millisecond values as well as server-authored Firestore Timestamps. */
private fun QuerySnapshot.toReportedComments(): List<ReportedComment> = documents.map { document ->
    ReportedComment(
        reportId = document.getString("reportId") ?: document.id,
        commentId = document.getString("commentId").orEmpty(),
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
