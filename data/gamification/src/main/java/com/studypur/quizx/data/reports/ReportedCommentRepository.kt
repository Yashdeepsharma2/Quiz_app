package com.studypur.quizx.data.reports

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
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

    suspend fun getPendingReports(limit: Long = 50L): List<ReportedComment>
    suspend fun loadOlderPendingReports(beforeReportId: String, limit: Long = 50L): List<ReportedComment>
    suspend fun setStatus(reportId: String, newStatus: String)
}

@Singleton
class ReportedCommentRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ReportedCommentRepository {

    override suspend fun reportComment(
        reporterId: String,
        commentId: String,
        questionId: String,
        reason: String
    ): String {
        val ref = firestore.collection("reportedComments").document()
        val payload = mapOf(
            "reportId" to ref.id,
            "commentId" to commentId,
            "questionId" to questionId,
            "reporterId" to reporterId,
            "reason" to reason.take(500),
            "status" to "PENDING",
            "timestamp" to FieldValue.serverTimestamp()
        )
        ref.set(payload).await()
        return ref.id
    }

    override suspend fun getPendingReports(limit: Long): List<ReportedComment> =
        firestore.collection("reportedComments")
            .whereEqualTo("status", "PENDING")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(ReportedComment::class.java)

    override suspend fun loadOlderPendingReports(beforeReportId: String, limit: Long): List<ReportedComment> {
        val boundary = firestore.collection("reportedComments")
            .document(beforeReportId).get().await()
        if (!boundary.exists()) return emptyList()
        return firestore.collection("reportedComments")
            .whereEqualTo("status", "PENDING")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .startAfter(boundary)
            .limit(limit)
            .get()
            .await()
            .toObjects(ReportedComment::class.java)
    }

    override suspend fun setStatus(reportId: String, newStatus: String) {
        require(newStatus in setOf("PENDING", "RESOLVED", "DISMISSED")) {
            "Invalid status $newStatus"
        }
        firestore.collection("reportedComments")
            .document(reportId)
            .update("status", newStatus)
            .await()
    }
}
