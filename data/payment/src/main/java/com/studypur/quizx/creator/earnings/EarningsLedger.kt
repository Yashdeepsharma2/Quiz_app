package com.studypur.quizx.creator.earnings

data class EarningsLedger(
    val entryId: String = "",
    val paymentId: String = "",
    val creatorId: String = "",
    val itemId: String = "", // batch/test
    val totalAmount: Double = 0.0,
    val razorpayFee: Double = 0.0,
    val gstOnFee: Double = 0.0,
    val netAmount: Double = 0.0,
    val creatorShare: Double = 0.0, // 80% of netAmount
    val ownerShare: Double = 0.0,   // 20% of netAmount
    val status: String = "EARNED",  // EARNED / SETTLED
    val createdAt: Long = System.currentTimeMillis()
)
