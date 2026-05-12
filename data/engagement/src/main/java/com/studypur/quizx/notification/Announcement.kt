package com.studypur.quizx.notification

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

/**
 * `createdAt` uses [ServerTimestamp]: on create the repository writes
 * a map with `FieldValue.serverTimestamp()` so the owner can't backdate
 * announcements. The previous client-side `System.currentTimeMillis()`
 * default is gone.
 */
data class Announcement(
    val announcementId: String = "",
    val title: String = "",
    val message: String = "",
    val imageUrl: String = "", // optional
    val targetType: String = "ALL", // ALL / EXAM / STATE / BATCH
    val targetId: String = "",
    @ServerTimestamp val createdAt: Date? = null
)
