package com.studypur.quizx.data.payments

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.payment.Payment
import com.studypur.quizx.payment.RefundRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Reads the user's payment history + drives the `requestRefund` Cloud
 * Function. Refunds are server-only (the CF performs validation,
 * idempotency checks, and writes the `refundRequests` doc), so this
 * repo is mostly a thin observer + callable bridge.
 */
interface PaymentRepository {
    /** Live feed of the calling user's most-recent successful payments. */
    fun observePaymentsForUser(userId: String, limit: Long = DEFAULT_PAGE_SIZE): Flow<List<Payment>>

    /**
     * Live feed of refundRequests created by [userId], so the UI can
     * show "Refund pending" / "Refund approved" / "Refund rejected"
     * alongside the parent payment.
     */
    fun observeRefundRequestsForUser(userId: String): Flow<List<RefundRequest>>

    /**
     * Calls the `requestRefund` Cloud Function. Returns the resulting
     * refundRequestId on success. Errors propagate as exceptions so
     * the ViewModel can surface them in the UI.
     */
    suspend fun requestRefund(paymentId: String, reason: String): String

    companion object {
        const val DEFAULT_PAGE_SIZE: Long = 50L
    }
}

@Singleton
class PaymentRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : PaymentRepository {

    override fun observePaymentsForUser(userId: String, limit: Long): Flow<List<Payment>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION_PAYMENTS)
            .whereEqualTo("userId", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(Payment::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override fun observeRefundRequestsForUser(userId: String): Flow<List<RefundRequest>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION_REFUND_REQUESTS)
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(RefundRequest::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun requestRefund(paymentId: String, reason: String): String {
        val payload = mapOf(
            "paymentId" to paymentId,
            "reason" to reason
        )
        val result = functions.getHttpsCallable("requestRefund").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: error("Empty response from requestRefund.")
        return data["refundRequestId"] as? String ?: error("Backend did not return refundRequestId.")
    }

    private companion object {
        const val COLLECTION_PAYMENTS = "payments"
        const val COLLECTION_REFUND_REQUESTS = "refundRequests"
    }
}
