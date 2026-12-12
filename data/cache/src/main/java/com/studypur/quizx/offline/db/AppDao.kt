package com.studypur.quizx.offline.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AppDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatches(batches: List<BatchEntity>)

    @Query("SELECT * FROM batches")
    suspend fun getAllBatches(): List<BatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTests(tests: List<TestEntity>)

    @Query("DELETE FROM tests WHERE batchId = :batchId")
    suspend fun removeTests(batchId: String)

    @androidx.room.Transaction
    suspend fun replaceTests(batchId: String, rows: List<TestEntity>) {
        require(rows.all { it.batchId == batchId })
        removeTests(batchId)
        insertTests(rows)
    }

    @Query("SELECT * FROM tests WHERE batchId = :batchId")
    suspend fun getTestsForBatch(batchId: String): List<TestEntity>

    @Query("SELECT * FROM tests WHERE testId = :testId")
    suspend fun getTestById(testId: String): TestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<QuestionEntity>)

    @Query("SELECT * FROM questions WHERE testId = :testId ORDER BY sortPosition")
    suspend fun getQuestionsForTest(testId: String): List<QuestionEntity>

    @Query("DELETE FROM questions WHERE testId = :testId")
    suspend fun removeQuestions(testId: String)

    @androidx.room.Transaction
    suspend fun replaceQuestions(testId: String, rows: List<QuestionEntity>) {
        require(rows.all { it.testId == testId })
        removeQuestions(testId)
        insertQuestions(rows)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubjects(subjects: List<SubjectEntity>)

    @Query("SELECT * FROM subjects WHERE batchId = :batchId")
    suspend fun getSubjectsForBatch(batchId: String): List<SubjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query("SELECT * FROM chapters WHERE subjectId = :subjectId")
    suspend fun getChaptersForSubject(subjectId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContents(contents: List<ContentEntity>)

    @Query("SELECT * FROM contents WHERE chapterId = :chapterId")
    suspend fun getContentsForChapter(chapterId: String): List<ContentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTestAttempt(attempt: TestAttemptEntity)

    @Query("SELECT * FROM test_attempts WHERE userId = :uid AND status = 'SUBMITTED' AND isSynced = 0 ORDER BY submittedAt")
    suspend fun getUnsyncedAttempts(uid: String): List<TestAttemptEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM test_attempts WHERE userId = :uid AND attemptId = :id AND status = 'SUBMITTED' AND isSynced = 0)")
    fun observePending(uid: String, id: String): kotlinx.coroutines.flow.Flow<Boolean>

    @Query("SELECT * FROM test_attempts WHERE userId = :uid AND attemptId = :id")
    suspend fun findAttempt(uid: String, id: String): TestAttemptEntity?

    @androidx.room.Transaction
    suspend fun saveDraft(row: TestAttemptEntity) {
        val prior = findAttempt(row.userId, row.attemptId)
        if (prior == null || (prior.status != "SUBMITTED" && prior.lastSavedAt <= row.lastSavedAt)) {
            insertTestAttempt(row)
        }
    }

    @Query("SELECT * FROM test_attempts WHERE userId = :userId AND testId = :testId AND status IN ('IN_PROGRESS', 'PAUSED') ORDER BY startedAt DESC LIMIT 1")
    suspend fun getLocalInProgressAttempt(userId: String, testId: String): TestAttemptEntity?

    @Query("UPDATE test_attempts SET isSynced = 1 WHERE attemptId = :attemptId")
    suspend fun markAttemptSynced(attemptId: String)
}
