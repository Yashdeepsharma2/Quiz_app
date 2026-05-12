package com.studypur.quizx.creator.questions

data class ReportedQuestion(
    val reportId: String = "",
    val questionId: String = "",
    val testId: String = "",
    val reporterId: String = "",
    val reason: String = "",
    val status: String = "PENDING", // PENDING, RE_EVALUATING, RESOLVED, DISMISSED
    val timestamp: Long = System.currentTimeMillis()
)
