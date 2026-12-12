package com.studypur.quizx.team

enum class TeamRoomStatus {
    LOBBY, IN_PROGRESS, ENDED;

    companion object {
        fun parse(raw: String?): TeamRoomStatus = when (raw?.uppercase()) {
            "LOBBY" -> LOBBY
            "IN_PROGRESS" -> IN_PROGRESS
            "ENDED" -> ENDED
            else -> LOBBY
        }
    }
}

data class TeamRoom(
    val roomId: String = "",
    val testId: String = "",
    val testTitle: String = "",
    val ownerId: String = "",
    val joinCode: String = "",
    val status: String = TeamRoomStatus.LOBBY.name,
    val questionIds: List<String> = emptyList(),
    val currentQuestionIndex: Int = -1,
    val sharedAnswers: Map<String, String> = emptyMap(),
    val score: Double = 0.0,
    val memberIds: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val startedAt: Long = 0L,
    val endedAt: Long = 0L
) {
    val statusEnum: TeamRoomStatus get() = TeamRoomStatus.parse(status)
}

data class TeamMember(
    val userId: String = "",
    val displayName: String = "",
    val role: String = "MEMBER",
    val joinedAt: Long = 0L,
    val lastSeenAt: Long = 0L,
    val avatarUrl: String = "",
    val left: Boolean = false
)

data class TeamActivity(
    val activityId: String = "",
    val userId: String = "",
    val displayName: String = "",
    val message: String = "",
    val attachment: String = "",
    val createdAt: Long = 0L
)
