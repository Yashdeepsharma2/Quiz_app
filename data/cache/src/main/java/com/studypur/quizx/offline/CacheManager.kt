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
    private fun cache(context: Context) = AppDatabase.getDatabase(
        context, requireNotNull(com.studypur.quizx.auth.session.GetSession.getUserId(context))
    ).appDao()


    suspend fun saveBatches(context: Context, batches: List<Batch>) {
        val dao = cache(context)
        val entities = batches.map {
            BatchEntity(it.batchId, it.title, it.description, it.examName, it.price, it.isPaid, System.currentTimeMillis())
        }
        dao.insertBatches(entities)
    }

    suspend fun getCachedBatches(context: Context): List<Batch> {
        val dao = cache(context)
        return dao.getAllBatches().map {
            Batch(batchId = it.batchId, title = it.title, description = it.description, examName = it.examName, price = it.price, isPaid = it.isPaid)
        }
    }

    suspend fun saveTests(context: Context, tests: List<TestModel>, batchId: String? = null) {
        val dao = cache(context)
        val entities = tests.map {
            TestEntity(it.testId, it.title, it.duration, it.batchId, it.totalMarks, System.currentTimeMillis(), it.isPaid, it.isDemo, it.price)
        }
        if (batchId == null) dao.insertTests(entities) else dao.replaceTests(batchId, entities)
    }

    suspend fun getCachedTests(context: Context, batchId: String): List<TestModel> {
        val dao = cache(context)
        return dao.getTestsForBatch(batchId).map {
            TestModel(testId = it.testId, title = it.title, duration = it.duration, batchId = it.batchId, totalMarks = it.totalMarks, isPaid = it.paid, isDemo = it.demo, price = it.price)
        }
    }

    suspend fun getCachedTestById(context: Context, testId: String): TestModel? {
        val dao = cache(context)
        val it = dao.getTestById(testId)
        return if (it != null) {
            TestModel(testId = it.testId, title = it.title, duration = it.duration, batchId = it.batchId, totalMarks = it.totalMarks, isPaid = it.paid, isDemo = it.demo, price = it.price)
        } else {
            null
        }
    }

    suspend fun saveQuestions(context: Context, testId: String, questions: List<Question>) {
        val dao = cache(context)
        val entities = questions.mapIndexed { position, it ->
            QuestionEntity(
                sortPosition = position,
                questionId = it.questionId,
                testId = it.testId,
                questionText = it.questionText,
                optionA = it.optionA,
                optionB = it.optionB,
                optionC = it.optionC,
                optionD = it.optionD,
                imageUrl = it.imageUrl,
                optionAImageUrl = it.optionAImageUrl,
                optionBImageUrl = it.optionBImageUrl,
                optionCImageUrl = it.optionCImageUrl,
                optionDImageUrl = it.optionDImageUrl,
                marks = it.marks,
                negativeMarks = it.negativeMarks,
                subject = it.subject,
                topic = it.topic
            )
        }
        dao.replaceQuestions(testId, entities)
    }

    suspend fun getCachedQuestions(context: Context, testId: String): List<Question> {
        val dao = cache(context)
        return dao.getQuestionsForTest(testId).map {
            Question(
                questionId = it.questionId,
                testId = it.testId,
                questionText = it.questionText,
                optionA = it.optionA,
                optionB = it.optionB,
                optionC = it.optionC,
                optionD = it.optionD,
                imageUrl = it.imageUrl,
                optionAImageUrl = it.optionAImageUrl,
                optionBImageUrl = it.optionBImageUrl,
                optionCImageUrl = it.optionCImageUrl,
                optionDImageUrl = it.optionDImageUrl,
                marks = it.marks,
                negativeMarks = it.negativeMarks,
                subject = it.subject,
                topic = it.topic
            )
        }
    }

    suspend fun saveSubjects(context: Context, subjects: List<Subject>) {
        val dao = cache(context)
        val entities = subjects.map {
            SubjectEntity(it.subjectId, it.batchId, it.name, it.orderIndex, System.currentTimeMillis())
        }
        dao.insertSubjects(entities)
    }

    suspend fun getCachedSubjects(context: Context, batchId: String): List<Subject> {
        val dao = cache(context)
        return dao.getSubjectsForBatch(batchId).map {
            Subject(subjectId = it.subjectId, batchId = it.batchId, name = it.name, orderIndex = it.orderIndex)
        }
    }

    suspend fun saveChapters(context: Context, chapters: List<Chapter>) {
        val dao = cache(context)
        val entities = chapters.map {
            ChapterEntity(it.chapterId, it.subjectId, it.name, it.orderIndex, System.currentTimeMillis())
        }
        dao.insertChapters(entities)
    }

    suspend fun getCachedChapters(context: Context, subjectId: String): List<Chapter> {
        val dao = cache(context)
        return dao.getChaptersForSubject(subjectId).map {
            Chapter(chapterId = it.chapterId, subjectId = it.subjectId, name = it.name, orderIndex = it.orderIndex)
        }
    }

    suspend fun saveContents(context: Context, contents: List<Content>) {
        val dao = cache(context)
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
        val dao = cache(context)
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
