package com.studypur.quizx.content.viewer

data class ChatMessage(
    val messageId: String = "",
    val contentId: String = "", // Also used as roomId for chatrooms
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val mediaUrl: String? = null,
    val mediaType: String? = null, // e.g. "IMAGE", "DOCUMENT", "VOICE"
    val timestamp: Long = System.currentTimeMillis(),
    val seenBy: List<String> = emptyList()
)

data class DoubtRequest(
    val contentId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val status: String = "RAISED", // RAISED, RESOLVED
    val timestamp: Long = System.currentTimeMillis()
)
