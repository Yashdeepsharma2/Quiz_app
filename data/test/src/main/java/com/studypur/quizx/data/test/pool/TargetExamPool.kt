package com.studypur.quizx.data.test.pool

data class TargetExamPool(
    val examId: String = "",
    val name: String = "",
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
