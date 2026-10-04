package com.studypur.quizx.creator.questions

import java.util.Date

data class ReportedQuestion(
    val reportId: String = "",
    val questionId: String = "",
    val testId: String = "",
    val testOwnerId: String = "",
    val reporterId: String = "",
    val reason: String = "",
    val status: String = "PENDING", // PENDING, RE_EVALUATING, RESOLVED, DISMISSED
    val timestamp: Long = System.currentTimeMillis(),
    val statusUpdatedAt: Date? = null,
    val updatedBy: String = ""
)
