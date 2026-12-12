package com.studypur.quizx.data.test

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.creator.questions.QuestionPrivate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/** Creators edit their own paired documents; students only read public questions. */
interface QuestionRepository {
    suspend fun getQuestionsForTest(testId: String): List<Question>
    suspend fun getQuestionsByIds(questionIds: List<String>): List<Question>
    suspend fun getPrivateQuestionsForTest(testId: String): List<QuestionPrivate>

    /** Atomically writes a public + private pair. Used by manual / AI / ZIP add. */
    suspend fun addQuestion(public: Question, private: QuestionPrivate)

    /** Atomically deletes the (public, private) pair for a given questionId. */
    suspend fun deleteQuestion(questionId: String)
    suspend fun bulkDelete(ids: Collection<String>)
    suspend fun bulkUpdateSection(ids: Collection<String>, section: String)
    suspend fun bulkUpdateOrder(rows: List<Question>)
    suspend fun updateQuestion(public: Question, private: QuestionPrivate?)
    suspend fun bulkAddParsed(testId: String, parsed: List<com.studypur.quizx.creator.questions.ParsedQuestion>)
}

@Singleton
class QuestionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : QuestionRepository {

    override suspend fun getQuestionsForTest(testId: String): List<Question> =
        firestore.collection(DbHelper.Collection.QUESTIONS)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .get()
            .await()
            .toObjects(Question::class.java)

    override suspend fun getQuestionsByIds(questionIds: List<String>): List<Question> {
        if (questionIds.isEmpty()) return emptyList()
        // Firestore `whereIn` caps at 30 ids per query; chunk to be safe and
        // preserve caller's order on return.
        val byId = mutableMapOf<String, Question>()
        questionIds.chunked(30).forEach { chunk ->
            val snap = firestore.collection(DbHelper.Collection.QUESTIONS)
                .whereIn(DbHelper.Field.QUESTION_ID, chunk)
                .get()
                .await()
            snap.toObjects(Question::class.java).forEach { byId[it.questionId] = it }
        }
        return questionIds.mapNotNull { byId[it] }
    }

    override suspend fun getPrivateQuestionsForTest(testId: String): List<QuestionPrivate> =
        firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .get()
            .await()
            .toObjects(QuestionPrivate::class.java)

    override suspend fun addQuestion(public: Question, private: QuestionPrivate) {
        require(public.questionId == private.questionId) {
            "public + private must share questionId"
        }
        require(public.testId == private.testId) {
            "public + private must share testId"
        }
        val batch = firestore.batch()
        batch.set(
            firestore.collection(DbHelper.Collection.QUESTIONS).document(public.questionId),
            public
        )
        batch.set(
            firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE).document(public.questionId),
            private
        )
        batch.commit().await()
    }

    override suspend fun deleteQuestion(questionId: String) {
        val batch = firestore.batch()
        batch.delete(firestore.collection(DbHelper.Collection.QUESTIONS).document(questionId))
        batch.delete(firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE).document(questionId))
        batch.commit().await()
    }

    override suspend fun updateQuestion(public: Question, private: QuestionPrivate?) {
        if (private != null) addQuestion(public, private)
        else firestore.collection(DbHelper.Collection.QUESTIONS).document(public.questionId).set(public).await()
    }

    override suspend fun bulkDelete(ids: Collection<String>) = editPairs(ids) { batch, ref -> batch.delete(ref) }

    override suspend fun bulkUpdateSection(ids: Collection<String>, section: String) =
        editPairs(ids) { batch, ref -> batch.update(ref, "section", section) }

    override suspend fun bulkUpdateOrder(rows: List<Question>) {
        val order = rows.mapIndexed { index, row -> row.questionId to index }.toMap()
        editPairs(order.keys) { batch, ref -> batch.update(ref, "orderIndex", order.getValue(ref.id)) }
    }

    private suspend fun editPairs(
        ids: Collection<String>,
        edit: (com.google.firebase.firestore.WriteBatch, com.google.firebase.firestore.DocumentReference) -> Unit
    ) {
        ids.chunked(250).forEach { chunk ->
            val batch = firestore.batch()
            for (id in chunk) {
                edit(batch, firestore.collection(DbHelper.Collection.QUESTIONS).document(id))
                edit(batch, firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE).document(id))
            }
            batch.commit().await()
        }
    }

    override suspend fun bulkAddParsed(
        testId: String,
        parsed: List<com.studypur.quizx.creator.questions.ParsedQuestion>
    ) {
        if (parsed.isEmpty()) return
        val publicCol = firestore.collection(DbHelper.Collection.QUESTIONS)
        val privateCol = firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE)
        // Each question contributes 2 writes; cap chunks at 250 so we
        // stay safely under Firestore's 500-op batch limit.
        parsed.chunked(250).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { p ->
                val finalParsed = p.copy(testId = testId)
                batch.set(publicCol.document(finalParsed.questionId), finalParsed.toPublic())
                batch.set(privateCol.document(finalParsed.questionId), finalParsed.toPrivate())
            }
            batch.commit().await()
        }
    }
}
