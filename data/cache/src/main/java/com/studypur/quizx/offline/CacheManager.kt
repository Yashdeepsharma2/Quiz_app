package com.studypur.quizx.offline

import android.content.Context
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.offline.db.AppDatabase
import com.studypur.quizx.offline.db.BatchEntity
import com.studypur.quizx.offline.db.QuestionEntity
import com.studypur.quizx.creator.batch.Chapter
import com.studypur.quizx.creator.batch.Subject
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.offline.db.TestEntity
import com.studypur.quizx.offline.db.SubjectEntity
import com.studypur.quizx.offline.db.ChapterEntity
import com.studypur.quizx.offline.db.ContentEntity

object CacheManager {

    suspend fun saveBatches(context: Context, batches: List<Batch>) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val entities = batches.map {
            BatchEntity(it.batchId, it.title, it.description, it.examName, it.price, it.isPaid, System.currentTimeMillis())
        }
        dao.insertBatches(entities)
    }

    suspend fun getCachedBatches(context: Context): List<Batch> {
        val dao = AppDatabase.getDatabase(context).appDao()
        return dao.getAllBatches().map {
            Batch(batchId = it.batchId, title = it.title, description = it.description, examName = it.examName, price = it.price, isPaid = it.isPaid)
        }
    }

    suspend fun saveTests(context: Context, tests: List<TestModel>) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val entities = tests.map {
            TestEntity(it.testId, it.title, it.duration, it.batchId, it.totalMarks, System.currentTimeMillis())
        }
        dao.insertTests(entities)
    }

    suspend fun getCachedTests(context: Context, batchId: String): List<TestModel> {
        val dao = AppDatabase.getDatabase(context).appDao()
        return dao.getTestsForBatch(batchId).map {
            TestModel(testId = it.testId, title = it.title, duration = it.duration, batchId = it.batchId, totalMarks = it.totalMarks)
        }
    }

    suspend fun getCachedTestById(context: Context, testId: String): TestModel? {
        val dao = AppDatabase.getDatabase(context).appDao()
        val it = dao.getTestById(testId)
        return if (it != null) {
            TestModel(testId = it.testId, title = it.title, duration = it.duration, batchId = it.batchId, totalMarks = it.totalMarks)
        } else {
            null
        }
    }

    suspend fun saveQuestions(context: Context, questions: List<Question>) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val entities = questions.map {
            QuestionEntity(
                questionId = it.questionId,
                testId = it.testId,
                questionText = it.questionText,
                optionA = it.optionA,
                optionB = it.optionB,
                optionC = it.optionC,
                optionD = it.optionD,
                marks = it.marks,
                negativeMarks = it.negativeMarks,
                subject = it.subject,
                topic = it.topic
            )
        }
        dao.insertQuestions(entities)
    }

    suspend fun getCachedQuestions(context: Context, testId: String): List<Question> {
        val dao = AppDatabase.getDatabase(context).appDao()
        return dao.getQuestionsForTest(testId).map {
            Question(
                questionId = it.questionId,
                testId = it.testId,
                questionText = it.questionText,
                optionA = it.optionA,
                optionB = it.optionB,
                optionC = it.optionC,
                optionD = it.optionD,
                marks = it.marks,
                negativeMarks = it.negativeMarks,
                subject = it.subject,
                topic = it.topic
            )
        }
    }

    suspend fun saveSubjects(context: Context, subjects: List<Subject>) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val entities = subjects.map {
            SubjectEntity(it.subjectId, it.batchId, it.name, it.orderIndex, System.currentTimeMillis())
        }
        dao.insertSubjects(entities)
    }

    suspend fun getCachedSubjects(context: Context, batchId: String): List<Subject> {
        val dao = AppDatabase.getDatabase(context).appDao()
        return dao.getSubjectsForBatch(batchId).map {
            Subject(subjectId = it.subjectId, batchId = it.batchId, name = it.name, orderIndex = it.orderIndex)
        }
    }

    suspend fun saveChapters(context: Context, chapters: List<Chapter>) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val entities = chapters.map {
            ChapterEntity(it.chapterId, it.subjectId, it.name, it.orderIndex, System.currentTimeMillis())
        }
        dao.insertChapters(entities)
    }

    suspend fun getCachedChapters(context: Context, subjectId: String): List<Chapter> {
        val dao = AppDatabase.getDatabase(context).appDao()
        return dao.getChaptersForSubject(subjectId).map {
            Chapter(chapterId = it.chapterId, subjectId = it.subjectId, name = it.name, orderIndex = it.orderIndex)
        }
    }

    suspend fun saveContents(context: Context, contents: List<Content>) {
        val dao = AppDatabase.getDatabase(context).appDao()
        val entities = contents.map {
            ContentEntity(
                contentId = it.contentId, chapterId = it.chapterId, type = it.type,
                title = it.title, description = it.description, fileUrl = it.fileUrl,
                videoUrl = it.videoUrl, textData = it.textData, isFreePreview = it.isFreePreview,
                createdBy = it.createdBy, lastUpdated = System.currentTimeMillis()
            )
        }
        dao.insertContents(entities)
    }

    suspend fun getCachedContents(context: Context, chapterId: String): List<Content> {
        val dao = AppDatabase.getDatabase(context).appDao()
        return dao.getContentsForChapter(chapterId).map {
            Content(
                contentId = it.contentId, chapterId = it.chapterId, type = it.type,
                title = it.title, description = it.description, fileUrl = it.fileUrl,
                videoUrl = it.videoUrl, textData = it.textData, isFreePreview = it.isFreePreview,
                createdBy = it.createdBy
            )
        }
    }
}
