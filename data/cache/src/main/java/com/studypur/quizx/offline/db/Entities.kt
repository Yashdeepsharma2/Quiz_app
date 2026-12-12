package com.studypur.quizx.offline.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "batches")
data class BatchEntity(
    @PrimaryKey val batchId: String,
    val title: String,
    val description: String,
    val examName: String,
    val price: Double,
    val isPaid: Boolean,
    val lastUpdated: Long
)

@Entity(tableName = "tests")
data class TestEntity(
    @PrimaryKey val testId: String,
    val title: String,
    val duration: Int,
    val batchId: String,
    val totalMarks: Double,
    val lastUpdated: Long,
    @ColumnInfo(defaultValue = "0") val paid: Boolean = false,
    @ColumnInfo(defaultValue = "0") val demo: Boolean = false,
    @ColumnInfo(defaultValue = "0") val price: Double = 0.0
)

@Entity(tableName = "questions")
data class QuestionEntity(
    @PrimaryKey val questionId: String,
    val testId: String,
    val questionText: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val marks: Double,
    val negativeMarks: Double,
    val subject: String,
    val topic: String,
    @ColumnInfo(defaultValue = "''") val imageUrl: String = "",
    @ColumnInfo(defaultValue = "''") val optionAImageUrl: String = "",
    @ColumnInfo(defaultValue = "''") val optionBImageUrl: String = "",
    @ColumnInfo(defaultValue = "''") val optionCImageUrl: String = "",
    @ColumnInfo(defaultValue = "''") val optionDImageUrl: String = "",
    @ColumnInfo(defaultValue = "0") val sortPosition: Int = 0
)

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey val subjectId: String,
    val batchId: String,
    val name: String,
    val orderIndex: Int,
    val lastUpdated: Long
)

@Entity(tableName = "chapters")
data class ChapterEntity(
    @PrimaryKey val chapterId: String,
    val subjectId: String,
    val name: String,
    val orderIndex: Int,
    val lastUpdated: Long
)

@Entity(tableName = "contents")
data class ContentEntity(
    @PrimaryKey val contentId: String,
    val chapterId: String,
    val type: String,
    val title: String,
    val description: String,
    val fileUrl: String,
    val videoUrl: String,
    val textData: String,
    val isFreePreview: Boolean,
    val createdBy: String,
    val localFilePath: String? = null, // for downloaded PDFs
    val lastUpdated: Long
)

@Entity(tableName = "test_attempts")
data class TestAttemptEntity(
    @PrimaryKey val attemptId: String,
    val testId: String,
    val userId: String,
    val startedAt: Long,
    val submittedAt: Long = 0L,
    val answersJson: String, // Serialize Map<String, String> to JSON
    val currentIndex: Int = 0,
    val markedForReviewJson: String = "[]",
    val questionTimeMsJson: String = "{}",
    val status: String = "IN_PROGRESS",
    val isSynced: Boolean,
    @ColumnInfo(defaultValue = "0") val pausedAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val totalPausedMs: Long = 0,
    @ColumnInfo(defaultValue = "0") val lastSavedAt: Long = 0
)
