package com.studypur.quizx.creator.earnings

import com.google.firebase.Timestamp

data class PayoutRequest(
    val requestId: String = "",
    val creatorId: String = "",
    val amount: Double = 0.0,
    val status: String = "PENDING", // PENDING / APPROVED / PAID / REJECTED
    val createdAt: Timestamp? = null,
    val processedAt: Timestamp? = null,
    val processedBy: String = "",
    val paidAt: Timestamp? = null,
    val paidBy: String = "",
    val paymentReference: String = "",
    val payoutVerificationConfirmed: Boolean = false,
    val payoutStatusRevertedAt: Timestamp? = null,
    val payoutStatusRevertedBy: String = "",
    val payoutStatusRevertReason: String = ""
)
