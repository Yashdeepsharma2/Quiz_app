package com.studypur.quizx.data.reports

import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Owner-side aggregation reads — counts of pending items across
 * collections that the OWNER role needs to triage.
 *
 * Uses Firestore `count()` aggregation queries (cheap — one query per
 * collection scans the index, doesn't fetch documents). Used to be done
 * inline from the `Reports` screen; centralised here for testability +
 * so any future caller (analytics, scheduled reports) doesn't duplicate
 * the queries.
 */
data class PendingCounts(
    val pendingReports: Long = 0,
    val pendingCommentReports: Long = 0,
    val pendingPayouts: Long = 0,
    val pendingCreatorRequests: Long = 0,
    val pendingRefunds: Long = 0
)

interface OperationsReportRepository {
    suspend fun getPendingCounts(): PendingCounts
}

@Singleton
class OperationsReportRepositoryImpl @Inject constructor(
    private val functions: FirebaseFunctions,
    private val firestore: FirebaseFirestore
) : OperationsReportRepository {

    override suspend fun getPendingCounts(): PendingCounts {
        val pendingReports = firestore.collection("reportedQuestions")
            .whereEqualTo("status", "PENDING")
            .count().get(AggregateSource.SERVER).await().count
        val pendingCommentReports = firestore.collection("reportedComments")
            .whereEqualTo("status", "PENDING")
            .count().get(AggregateSource.SERVER).await().count
        val pendingPayouts = firestore.collection("payoutRequests")
            .whereEqualTo("status", "PENDING")
            .count().get(AggregateSource.SERVER).await().count
        val response = functions.getHttpsCallable("countPendingCreatorRequests").call().await().data as Map<*, *>
        check(response["success"] == true)
        val pendingCreators = (response["count"] as Number).toLong()
        val pendingRefunds = firestore.collection("refundRequests")
            .whereEqualTo("status", "PENDING")
            .count().get(AggregateSource.SERVER).await().count
        return PendingCounts(
            pendingReports = pendingReports,
            pendingCommentReports = pendingCommentReports,
            pendingPayouts = pendingPayouts,
            pendingCreatorRequests = pendingCreators,
            pendingRefunds = pendingRefunds
        )
    }
}
