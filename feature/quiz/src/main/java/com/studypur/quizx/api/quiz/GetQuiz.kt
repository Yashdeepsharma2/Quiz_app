package com.studypur.quizx.api.quiz

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.ApiHelper
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.creator.quiz.TestModel
import kotlinx.coroutines.tasks.await

/**
 * Read access for a single test + its public questions. Mirrors the inlined
 * Firestore reads in [com.studypur.quizx.student.quiz.TakeQuiz] but exposes
 * a tidy Result-typed API so non-Compose callers (analytics, batch jobs)
 * don't have to roll their own.
 *
 * Never reads `questionsPrivate` — that collection is server-only and
 * Firestore rules deny client reads of it. Grading flows through the
 * `submitTestAttempt` Cloud Function, never this object.
 */
object GetQuiz {

    /** Fetch the test metadata document. */
    suspend fun getTest(testId: String): Result<TestModel?> = ApiHelper.runApi("GetQuiz") {
        val snap = FirebaseFirestore.getInstance()
            .collection(DbHelper.Collection.TESTS)
            .document(testId)
            .get()
            .await()
        if (snap.exists()) snap.toObject(TestModel::class.java) else null
    }

    /** Fetch all public question rows for a given testId. */
    suspend fun getQuestions(testId: String): Result<List<Question>> = ApiHelper.runApi("GetQuiz") {
        FirebaseFirestore.getInstance()
            .collection(DbHelper.Collection.QUESTIONS)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .get()
            .await()
            .toObjects(Question::class.java)
    }
}
