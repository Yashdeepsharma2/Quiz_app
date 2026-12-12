package com.studypur.quizx.result

data class ResultModel(
    val resultId: String = "",
    val userId: String = "",
    val testId: String = "",
    val attemptId: String = "",
    val score: Double = 0.0,
    val totalMarks: Double = 0.0,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val skippedCount: Int = 0,
    val accuracy: Double = 0.0,
    val topicPerformance: Map<String, Double> = emptyMap(), // Tracks Topic -> Accuracy %
    val timeTaken: Long = 0L, // in milliseconds
    val questionTimeMs: Map<String, Long> = emptyMap(),
    val review: List<ReviewEntry> = emptyList(),
    val createdAt: java.util.Date? = null
)

/**
 * Per-question review data populated by the `submitTestAttempt` Cloud Function.
 * Allows clients to render QuizReview without reading correctAnswer/explanation
 * from the public `questions` collection.
 */
data class ReviewEntry(
    val questionId: String = "",
    val selected: String = "",
    val correctAnswer: String = "",
    val explanation: String = "",
    val explanationImage: String = "",
    val outcome: String = "", // CORRECT / WRONG / SKIPPED
    val marksAwarded: Double = 0.0
)
