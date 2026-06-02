package com.studypur.quizx.content.viewer

data class Chatroom(
    val roomId: String = "",
    val name: String = "",
    val roomCode: String = "", // Used for joining if private
    val creatorId: String = "",
    val isPrivate: Boolean = true,
    val timestamp: Long = System.currentTimeMillis(),
    val activeUsers: List<String> = emptyList()
)
