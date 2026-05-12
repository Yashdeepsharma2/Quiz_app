package com.studypur.quizx.student.gamification

data class LeaderboardItem(
    val userId: String = "",
    val userName: String = "", // Default to "Student_XXXX" if no name provided
    val score: Double = 0.0,
    val rank: Int = 0
)
