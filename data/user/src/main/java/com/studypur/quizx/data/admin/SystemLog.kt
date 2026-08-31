package com.studypur.quizx.data.admin

data class SystemLog(
    val id: String = "",
    val timestamp: Long = 0L,
    val actorId: String = "",
    val actorRole: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val description: String = "",
    val metadata: Map<String, Any> = emptyMap()
)
