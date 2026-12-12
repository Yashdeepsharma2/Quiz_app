package com.studypur.quizx.creator.quiz

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

/**
 * `createdAt` uses [ServerTimestamp]: writes pass `null` and Firestore
 * stamps the server clock. `TestRepositoryImpl.upsertTest` preserves
 * the existing value on edits and only nulls it on first write.
 */
data class TestModel(
    val testId: String = "",
    val title: String = "",
    val description: String = "",
    val batchId: String = "",
    val state: String = "",
    val examName: String = "",
    val duration: Int = 0, // in minutes
    val totalQuestions: Int = 0,
    val totalMarks: Double = 0.0,
    val negativeMarking: Double = 0.0,
    val isPaid: Boolean = false,
    val price: Double = 0.0,
    val discountedPrice: Double = 0.0,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Date? = null,
    val title_lowercase: String = "",
    val examName_lowercase: String = "",
    val state_lowercase: String = "",
    val keywords: List<String> = emptyList(),
    val attemptCount: Int = 0,
    val isPinned: Boolean = false,
    val medium: String = "",
    val baseLanguage: String = "English",
    val targetExams: List<String> = emptyList(),
    val isDemo: Boolean = false,
    val folder: String = "",
    val thumbnailUrl: String = ""
)
