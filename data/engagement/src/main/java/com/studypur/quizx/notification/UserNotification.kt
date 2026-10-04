package com.studypur.quizx.notification

import java.util.Date

data class UserNotification(
    val notificationId: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "GENERAL", // Includes personal, moderation, settlement, payment, and followed-creator events.
    val isRead: Boolean = false,
    val createdAt: Date? = null,
    val routing: Map<String, String> = emptyMap()
)
