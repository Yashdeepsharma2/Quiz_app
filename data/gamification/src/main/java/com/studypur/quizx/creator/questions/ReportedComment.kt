package com.studypur.quizx.creator.questions

import java.util.Date

data class ReportedComment(
    val reportId: String = "",
    val commentId: String = "",
    val questionId: String = "",
    val testId: String = "",
    val testOwnerId: String = "",
    val reporterId: String = "",
    val reason: String = "",
    val status: String = "PENDING", // PENDING, RESOLVED, DISMISSED
    val timestamp: Long = System.currentTimeMillis(),
    val statusUpdatedAt: Date? = null,
    val updatedBy: String = ""
)
