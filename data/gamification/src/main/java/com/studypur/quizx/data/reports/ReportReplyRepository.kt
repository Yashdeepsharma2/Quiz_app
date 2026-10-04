package com.studypur.quizx.data.reports

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.creator.questions.ReportReply
import com.studypur.quizx.creator.questions.ReportType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Reads report conversation threads and sends replies through the trusted
 * Cloud Function, which checks that the caller is the reporter or the owner
 * of the report's test before writing or notifying the other participant.
 */
interface ReportReplyRepository {
    fun observeReplies(reportType: ReportType, reportId: String): Flow<List<ReportReply>>
    /** Returns true when a reporter reply reopened a resolved/dismissed report. */
    suspend fun sendReply(reportType: ReportType, reportId: String, message: String): Boolean
}

@Singleton
class ReportReplyRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : ReportReplyRepository {

    override fun observeReplies(reportType: ReportType, reportId: String): Flow<List<ReportReply>> = callbackFlow {
        val registration: ListenerRegistration = firestore.collection(reportType.collectionName)
            .document(reportId)
            .collection(REPLIES_COLLECTION)
            .orderBy(CREATED_AT_FIELD, Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.toObjects(ReportReply::class.java).orEmpty())
            }
        awaitClose { registration.remove() }
    }

    override suspend fun sendReply(
        reportType: ReportType,
        reportId: String,
        message: String
    ): Boolean {
        val result = functions.getHttpsCallable(REPLY_TO_REPORT_FUNCTION)
            .call(
                mapOf(
                    "reportType" to reportType.name,
                    "reportId" to reportId,
                    "message" to message.trim()
                )
            )
            .await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
        return data?.get("reopened") as? Boolean ?: false
    }

    private companion object {
        const val REPLIES_COLLECTION = "replies"
        const val CREATED_AT_FIELD = "createdAt"
        const val REPLY_TO_REPORT_FUNCTION = "replyToReport"
    }
}
