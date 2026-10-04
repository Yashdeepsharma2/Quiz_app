package com.studypur.quizx.data.earnings

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.studypur.quizx.creator.earnings.CreatorPayoutDetails
import com.studypur.quizx.creator.earnings.EarningsLedger
import com.studypur.quizx.creator.earnings.PayoutRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Aggregates the three earnings-related Firestore collections under one
 * repository because they're consumed together by every earnings screen
 * (creator MyEarnings + RequestPayout, owner Payouts).
 *
 * Side note: the actual creator/owner share split is server-stamped by
 * `verifyPayment` in the Cloud Function. Read paths below trust those
 * values; client write paths only file payout requests + creator-side
 * payout details.
 */
interface EarningsRepository {
    // --- Earnings ledger ---
    /**
     * All ledger entries (EARNED + SETTLED) for a creator. Used by
     * MyEarnings to show running totals across all statuses.
     */
    suspend fun getAllEntriesForCreator(creatorId: String): List<EarningsLedger>
    /**
     * Only EARNED entries — used by RequestPayout to compute the
     * available balance. Querying with status=EARNED at the Firestore
     * level avoids pulling settled history into a payout-eligibility
     * calculation.
     */
    suspend fun getEarnedEntriesForCreator(creatorId: String): List<EarningsLedger>
    /** Sum of `creatorShare` across EARNED entries. */
    suspend fun getEarnedTotalForCreator(creatorId: String): Double
    // --- Payout requests ---
    suspend fun getPayoutRequestsForCreator(creatorId: String): List<PayoutRequest>
    suspend fun getPendingPayoutRequests(): List<PayoutRequest>
    /** All payout request statuses for the owner settlement-management view. */
    suspend fun getAllPayoutRequests(): List<PayoutRequest>
    suspend fun hasPendingPayoutRequest(creatorId: String): Boolean
    suspend fun createPayoutRequest(creatorId: String, amount: Double): String

    // --- Creator payout details ---
    suspend fun getPayoutDetails(creatorId: String): CreatorPayoutDetails?
    suspend fun setPayoutDetails(details: CreatorPayoutDetails)
}

@Singleton
class EarningsRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : EarningsRepository {

    override suspend fun getAllEntriesForCreator(creatorId: String): List<EarningsLedger> =
        firestore.collection(LEDGER)
            .whereEqualTo("creatorId", creatorId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
            .toObjects(EarningsLedger::class.java)

    override suspend fun getEarnedEntriesForCreator(creatorId: String): List<EarningsLedger> =
        firestore.collection(LEDGER)
            .whereEqualTo("creatorId", creatorId)
            .whereEqualTo("status", "EARNED")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
            .toObjects(EarningsLedger::class.java)

    override suspend fun getEarnedTotalForCreator(creatorId: String): Double {
        val entries = getEarnedEntriesForCreator(creatorId)
        return entries.sumOf { it.creatorShare }
    }

    override suspend fun getPayoutRequestsForCreator(creatorId: String): List<PayoutRequest> =
        firestore.collection(REQUESTS)
            .whereEqualTo("creatorId", creatorId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
            .toObjects(PayoutRequest::class.java)

    override suspend fun getPendingPayoutRequests(): List<PayoutRequest> =
        firestore.collection(REQUESTS)
            .whereEqualTo("status", "PENDING")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
            .toObjects(PayoutRequest::class.java)

    override suspend fun getAllPayoutRequests(): List<PayoutRequest> =
        firestore.collection(REQUESTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
            .toObjects(PayoutRequest::class.java)

    override suspend fun hasPendingPayoutRequest(creatorId: String): Boolean =
        firestore.collection(REQUESTS)
            .whereEqualTo("creatorId", creatorId)
            .whereEqualTo("status", "PENDING")
            .limit(1)
            .get()
            .await()
            .isEmpty.not()

    override suspend fun createPayoutRequest(creatorId: String, amount: Double): String {
        require(amount > 0) { "amount must be positive" }
        val ref = firestore.collection(REQUESTS).document()
        // Map-based write so we can use FieldValue.serverTimestamp() on
        // createdAt (the data class declares Long which can't carry the
        // sentinel through type-safe serialization).
        ref.set(
            mapOf(
                "requestId" to ref.id,
                "creatorId" to creatorId,
                "amount" to amount,
                "status" to "PENDING",
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        return ref.id
    }

    override suspend fun getPayoutDetails(creatorId: String): CreatorPayoutDetails? {
        val snap = firestore.collection(DETAILS).document(creatorId).get().await()
        return if (snap.exists()) snap.toObject(CreatorPayoutDetails::class.java) else null
    }

    override suspend fun setPayoutDetails(details: CreatorPayoutDetails) {
        require(details.creatorId.isNotBlank()) { "creatorId required" }
        firestore.collection(DETAILS).document(details.creatorId).set(details).await()
    }

    private companion object {
        const val LEDGER = "earningsLedger"
        const val REQUESTS = "payoutRequests"
        const val DETAILS = "creatorPayoutDetails"
    }
}
