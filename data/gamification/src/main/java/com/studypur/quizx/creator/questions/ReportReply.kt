package com.studypur.quizx.creator.questions

import java.util.Date

/** The report collection a reply belongs to. */
enum class ReportType(val collectionName: String) {
    QUESTION("reportedQuestions"),
    COMMENT("reportedComments")
}

/**
 * A server-authored message in a question- or comment-report conversation.
 * Writes are performed by `replyToReport`; clients only read these rows.
 */
data class ReportReply(
    val replyId: String = "",
    val reportId: String = "",
    val reportType: String = "QUESTION",
    val senderId: String = "",
    val senderName: String = "",
    val senderRole: String = "STUDENT",
    val message: String = "",
    val createdAt: Date? = null
)
