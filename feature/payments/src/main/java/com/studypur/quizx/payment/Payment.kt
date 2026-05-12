package com.studypur.quizx.payment

data class Payment(
    val paymentId: String = "",
    val userId: String = "",
    val itemId: String = "", // batchId or testId
    val amount: Double = 0.0,
    val status: String = "PENDING", // PENDING / SUCCESS / FAILED
    val razorpayOrderId: String = "",
    val razorpayPaymentId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
