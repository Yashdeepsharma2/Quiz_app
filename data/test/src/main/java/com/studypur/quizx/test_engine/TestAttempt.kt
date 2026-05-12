package com.studypur.quizx.test_engine

data class TestAttempt(
    val attemptId: String = "",
    val userId: String = "",
    val testId: String = "",
    val answers: Map<String, String> = emptyMap(), // questionId -> selectedOption
    val startedAt: Long = System.currentTimeMillis(),
    val submittedAt: Long = 0L,
    val status: String = "IN_PROGRESS", // IN_PROGRESS / PAUSED / SUBMITTED
    val currentIndex: Int = 0,
    val markedForReview: List<String> = emptyList(),
    val questionTimeMs: Map<String, Long> = emptyMap(),
    val pausedAt: Long = 0L,
    val totalPausedMs: Long = 0L,
    val lastSavedAt: Long = System.currentTimeMillis()
)
