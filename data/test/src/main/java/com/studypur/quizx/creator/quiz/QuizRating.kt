package com.studypur.quizx.creator.quiz

data class QuizRating(
    val ratingId: String = "",
    val quizId: String = "",
    val userId: String = "",
    val userName: String = "",
    val stars: Int = 0, // 1 to 5
    val reviewText: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
