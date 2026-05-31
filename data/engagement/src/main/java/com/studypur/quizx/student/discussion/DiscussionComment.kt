package com.studypur.quizx.student.discussion

data class DiscussionComment(
    val commentId: String = "",
    val questionId: String = "",
    val userId: String = "",
    val userName: String = "",
    val text: String = "",
    val likesCount: Int = 0,
    val votedUserIds: List<String> = emptyList(),
    val replyToCommentId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
