package com.studypur.quizx.creator.earnings

data class PayoutRequest(
    val requestId: String = "",
    val creatorId: String = "",
    val amount: Double = 0.0,
    val status: String = "PENDING", // PENDING / APPROVED / PAID / REJECTED
    val createdAt: Long = System.currentTimeMillis()
)
