package com.studypur.quizx.creator.questions

data class ReportedComment(
    val reportId: String = "",
    val commentId: String = "",
    val questionId: String = "",
    val reporterId: String = "",
    val reason: String = "",
    val status: String = "PENDING", // PENDING, RESOLVED, DISMISSED
    val timestamp: Long = System.currentTimeMillis()
)
