package com.studypur.quizx.student.notes

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

/**
 * One free-form note. Stored at `notes/{noteId}` with userId-scoped reads.
 *
 * The optional `contentId` ties a note to a specific content item (PDF /
 * Video / Live class material) so the ContentScreen can show "your notes
 * for this lesson" inline. `contentId == ""` means a standalone note that
 * the user wrote outside any content context.
 *
 * `createdAt` and `updatedAt` use [ServerTimestamp]: writes pass null and
 * Firestore stamps the server clock. Clients can no longer backdate notes.
 */
data class Note(
    val noteId: String = "",
    val userId: String = "",
    val title: String = "",
    val body: String = "",
    val contentId: String = "",
    val contentTitle: String = "",
    @ServerTimestamp val createdAt: Date? = null,
    @ServerTimestamp val updatedAt: Date? = null
)
