package com.studypur.quizx.student.bookmarks

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

/**
 * One bookmarked question. Stored at `bookmarks/{userId}_{questionId}` so the
 * (userId, questionId) pair is naturally unique and reads/writes are O(1).
 *
 * The denormalised `questionText` + `correctAnswer` + `explanation` lets the
 * bookmark list render without a second round-trip to `questions`. Note that
 * `correctAnswer` and `explanation` are seeded from the result review (which
 * was server-authored) — the client never reads `questionsPrivate` directly.
 *
 * `createdAt` is a [ServerTimestamp]: writing the doc with this field
 * unset (null) makes Firestore stamp the server's clock. Clients can no
 * longer backdate their bookmarks.
 */
data class Bookmark(
    val bookmarkId: String = "",
    val userId: String = "",
    val bookmarkType: String = BookmarkType.QUESTION.name,
    val itemId: String = "",
    val title: String = "",
    val questionId: String = "",
    val batchId: String = "",
    val batchTitle: String = "",
    val testId: String = "",
    val testTitle: String = "",
    val questionText: String = "",
    val optionA: String = "",
    val optionB: String = "",
    val optionC: String = "",
    val optionD: String = "",
    val correctAnswer: String = "",
    val explanation: String = "",
    val outcome: String = "",
    val inRevisionSet: Boolean = false,
    @ServerTimestamp val createdAt: Date? = null
) {
    val typeEnum: BookmarkType get() = BookmarkType.parse(bookmarkType)
    val displayTitle: String
        get() = title.ifBlank {
            when (typeEnum) {
                BookmarkType.BATCH -> batchTitle
                BookmarkType.QUIZ -> testTitle
                BookmarkType.QUESTION -> testTitle
            }
        }

    val effectiveItemId: String
        get() = itemId.ifBlank {
            when (typeEnum) {
                BookmarkType.BATCH -> batchId
                BookmarkType.QUIZ -> testId
                BookmarkType.QUESTION -> questionId
            }
        }
}

enum class BookmarkType {
    QUESTION, QUIZ, BATCH;

    companion object {
        fun parse(raw: String?): BookmarkType {
            val cleaned = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == cleaned } ?: QUESTION
        }
    }
}
