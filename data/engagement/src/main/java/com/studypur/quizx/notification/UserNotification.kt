package com.studypur.quizx.notification

data class UserNotification(
    val notificationId: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "GENERAL", // TEST / RESULT / PAYMENT / EARNING / ANNOUNCEMENT / BATTLE
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
