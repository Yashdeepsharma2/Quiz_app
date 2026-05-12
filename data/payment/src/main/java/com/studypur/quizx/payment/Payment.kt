package com.studypur.quizx.payment

import com.google.firebase.Timestamp

/**
 * One row in `payments/{paymentId}`. Written exclusively by the
 * `verifyPayment` Cloud Function (and the Razorpay webhook). Clients
 * are read-only via the firestore.rules.
 *
 * `status` is a string (not enum) to match the Firestore field; values
 * are `"SUCCESS"`, `"PENDING"`, `"FAILED"`. The refund flow doesn't
 * mutate this field — refund state lives in a separate
 * `refundRequests/{id}` doc that points back via `paymentId`.
 */
data class Payment(
    val paymentId: String = "",
    val userId: String = "",
    val itemId: String = "",
    val amount: Double = 0.0,
    val status: String = "",
    val razorpayOrderId: String = "",
    val razorpayPaymentId: String = "",
    val createdAt: Timestamp? = null
) {
    /** Convenience: SUCCESS payments are the only ones eligible for a refund. */
    val isRefundable: Boolean get() = status == STATUS_SUCCESS

    companion object {
        const val STATUS_SUCCESS = "SUCCESS"
        const val STATUS_PENDING = "PENDING"
        const val STATUS_FAILED = "FAILED"
    }
}

/**
 * One row in `refundRequests/{id}`. Created by `requestRefund` (student
 * side) and progressed by `processRefund` (owner side). Used by the
 * student UI to surface the live state of an in-flight refund — so
 * the user sees "PENDING" rather than getting confused by an unchanged
 * payment status.
 */
data class RefundRequest(
    val refundRequestId: String = "",
    val paymentId: String = "",
    val userId: String = "",
    val itemId: String = "",
    val amount: Double = 0.0,
    val reason: String = "",
    val status: String = "",
    val createdAt: Timestamp? = null
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_REJECTED = "REJECTED"
    }
}
