package com.studypur.quizx.data.test

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.data.series.SeriesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface TestRepository {
    suspend fun getTest(testId: String): TestModel?
    suspend fun getTestsForBatch(batchId: String): List<TestModel>
    suspend fun getTestsCreatedBy(userId: String): List<TestModel>
    /**
     * All tests across all batches. Used by the global QuizList view when
     * no batch filter is applied. Don't use this for per-user pagination —
     * the cost grows with total catalogue size.
     */
    suspend fun getAllTests(): List<TestModel>
    /** Top-N tests by attemptCount. Used by the dashboard popular row. */
    suspend fun getPopular(limit: Long = 5): List<TestModel>

    /** Creates or replaces a test doc. Used by Create/Edit Quiz screens. */
    suspend fun upsertTest(test: TestModel)

    /**
     * Deletes a test along with all its public + private question docs.
     * Does NOT touch `testAttempts` or `results` — those are user
     * historical records and survive content cleanup. Firestore rules
     * gate this to the test's `createdBy`.
     */
    suspend fun deleteTestWithQuestions(testId: String)

    suspend fun updateTestPinnedStatus(testId: String, isPinned: Boolean)
    suspend fun updateTestDemoStatus(testId: String, isDemo: Boolean)
    suspend fun bulkDeleteTests(testIds: List<String>)
    suspend fun updateTestFolder(testId: String, folder: String)

    /**
     * Clones a test (and all its public + private questions) under new
     * IDs and the caller's userId. Returns the new testId. The clone
     * starts with `attemptCount = 0` so the original's popularity isn't
     * inherited.
     *
     * @param customTitle optional override for the cloned test's title;
     *        defaults to `"<original> (Copy)"` when null.
     */
    suspend fun duplicateTest(
        sourceTestId: String,
        callerUserId: String,
        customTitle: String? = null
    ): String

    /**
     * Clones a test into a different batch. The clone gets a new testId
     * with `batchId` overridden to [targetBatchId]. Questions are deep-
     * copied. Returns the new testId.
     */
    suspend fun duplicateTestToBatch(
        sourceTestId: String,
        targetBatchId: String,
        callerUserId: String
    ): String

    /**
     * Clones a test and appends the new clone to an existing series.
     * Combines [duplicateTest] + [SeriesRepository.addTestToSeries].
     * Returns the new testId.
     */
    suspend fun cloneTestToSeries(
        sourceTestId: String,
        seriesId: String,
        callerUserId: String
    ): String
}

@Singleton
class TestRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val seriesRepository: SeriesRepository
) : TestRepository {

    override suspend fun getTest(testId: String): TestModel? {
        val snap = firestore.collection(DbHelper.Collection.TESTS).document(testId).get().await()
        return if (snap.exists()) snap.toObject(TestModel::class.java) else null
    }

    override suspend fun getTestsForBatch(batchId: String): List<TestModel> =
        firestore.collection(DbHelper.Collection.TESTS)
            .whereEqualTo(DbHelper.Field.BATCH_ID, batchId)
            .get()
            .await()
            .toObjects(TestModel::class.java)

    override suspend fun getTestsCreatedBy(userId: String): List<TestModel> =
        firestore.collection(DbHelper.Collection.TESTS)
            .whereEqualTo(DbHelper.Field.CREATED_BY, userId)
            .get()
            .await()
            .toObjects(TestModel::class.java)

    override suspend fun getAllTests(): List<TestModel> =
        firestore.collection(DbHelper.Collection.TESTS)
            .get()
            .await()
            .toObjects(TestModel::class.java)

    override suspend fun getPopular(limit: Long): List<TestModel> =
        firestore.collection(DbHelper.Collection.TESTS)
            .orderBy("attemptCount", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(TestModel::class.java)

    override suspend fun upsertTest(test: TestModel) {
        require(test.testId.isNotBlank()) { "testId required" }
        // Map-based write so `createdAt` is server-stamped on first create
        // and untouched on edit. See `BatchRepositoryImpl.upsertBatch` for
        // the same pattern.
        val ref = firestore.collection(DbHelper.Collection.TESTS).document(test.testId)
        val isCreate = !ref.get().await().exists()
        val payload = mutableMapOf<String, Any?>(
            "testId" to test.testId,
            "title" to test.title,
            "thumbnailUrl" to test.thumbnailUrl,
            "description" to test.description,
            "batchId" to test.batchId,
            "state" to test.state,
            "examName" to test.examName,
            "duration" to test.duration,
            "totalQuestions" to test.totalQuestions,
            "totalMarks" to test.totalMarks,
            "negativeMarking" to test.negativeMarking,
            "isPaid" to test.isPaid,
            "price" to test.price,
            "discountedPrice" to test.discountedPrice,
            "createdBy" to test.createdBy,
            "title_lowercase" to test.title_lowercase,
            "examName_lowercase" to test.examName_lowercase,
            "state_lowercase" to test.state_lowercase,
            "keywords" to test.keywords,
            "attemptCount" to test.attemptCount,
            "targetExams" to test.targetExams,
            "isDemo" to test.isDemo
        )
        if (isCreate) {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }
        ref.set(payload, SetOptions.merge()).await()
    }

    override suspend fun deleteTestWithQuestions(testId: String) {
        // Pull every question doc tied to this test (public + private)
        // up-front, then issue chunked batch deletes. Firestore caps a
        // single batch at 500 ops; we cap at 450 to leave headroom for
        // the final test doc delete inside the same chunk-aware code.
        val publicQ = firestore.collection(DbHelper.Collection.QUESTIONS)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .get().await()
        val privateQ = firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE)
            .whereEqualTo(DbHelper.Field.TEST_ID, testId)
            .get().await()

        val docs = publicQ.documents + privateQ.documents
        docs.chunked(450).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
        // Finally, the test itself.
        firestore.collection(DbHelper.Collection.TESTS).document(testId).delete().await()
    }

    override suspend fun duplicateTest(
        sourceTestId: String,
        callerUserId: String,
        customTitle: String?
    ): String {
        val src = getTest(sourceTestId) ?: error("Source test not found")
        val newTestId = java.util.UUID.randomUUID().toString()
        val newTitle = customTitle ?: "${src.title} (Copy)"
        val cloned = src.copy(
            testId = newTestId,
            title = newTitle,
            createdBy = callerUserId,
            // null lets `upsertTest` stamp serverTimestamp on first create.
            createdAt = null,
            attemptCount = 0,
            title_lowercase = newTitle.lowercase()
        )
        upsertTest(cloned)
        cloneQuestions(sourceTestId, newTestId)
        return newTestId
    }

    override suspend fun duplicateTestToBatch(
        sourceTestId: String,
        targetBatchId: String,
        callerUserId: String
    ): String {
        val src = getTest(sourceTestId) ?: error("Source test not found")
        val newTestId = java.util.UUID.randomUUID().toString()
        val newTitle = src.title
        val cloned = src.copy(
            testId = newTestId,
            title = newTitle,
            batchId = targetBatchId,
            createdBy = callerUserId,
            createdAt = null,
            attemptCount = 0,
            title_lowercase = newTitle.lowercase()
        )
        upsertTest(cloned)
        cloneQuestions(sourceTestId, newTestId)
        return newTestId
    }

    override suspend fun cloneTestToSeries(
        sourceTestId: String,
        seriesId: String,
        callerUserId: String
    ): String {
        val newTestId = duplicateTest(sourceTestId, callerUserId)
        seriesRepository.addTestToSeries(seriesId, newTestId)
        return newTestId
    }

    /**
     * Deep-copies all public + private question docs from [sourceTestId]
     * into [targetTestId] with fresh question IDs. Shared by duplicate,
     * duplicateTestToBatch, and cloneTestToSeries.
     */
    private suspend fun cloneQuestions(sourceTestId: String, targetTestId: String) {
        val pubSnap = firestore.collection(DbHelper.Collection.QUESTIONS)
            .whereEqualTo(DbHelper.Field.TEST_ID, sourceTestId)
            .get().await()
        val privSnap = firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE)
            .whereEqualTo(DbHelper.Field.TEST_ID, sourceTestId)
            .get().await()
        val pubByQid = pubSnap
            .toObjects(com.studypur.quizx.creator.questions.Question::class.java)
            .associateBy { it.questionId }
        val privByQid = privSnap
            .toObjects(com.studypur.quizx.creator.questions.QuestionPrivate::class.java)
            .associateBy { it.questionId }

        val cloneOps = pubByQid.keys.map { oldQid ->
            val newQid = java.util.UUID.randomUUID().toString()
            val pub = pubByQid.getValue(oldQid).copy(questionId = newQid, testId = targetTestId)
            val priv = privByQid[oldQid]?.copy(questionId = newQid, testId = targetTestId)
                ?: com.studypur.quizx.creator.questions.QuestionPrivate(
                    questionId = newQid,
                    testId = targetTestId
                )
            Triple(newQid, pub, priv)
        }

        // Each cloned question is 2 ops; cap at 225 to stay under
        // Firestore's 500-op batch limit.
        cloneOps.chunked(225).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { (newQid, pub, priv) ->
                batch.set(firestore.collection(DbHelper.Collection.QUESTIONS).document(newQid), pub)
                batch.set(firestore.collection(DbHelper.Collection.QUESTIONS_PRIVATE).document(newQid), priv)
            }
            batch.commit().await()
        }
    }

    override suspend fun updateTestPinnedStatus(testId: String, isPinned: Boolean) {
        val testRef = firestore.collection(DbHelper.Collection.TESTS).document(testId)
        testRef.update("isPinned", isPinned).await()
    }

    override suspend fun updateTestDemoStatus(testId: String, isDemo: Boolean) {
        val testRef = firestore.collection(DbHelper.Collection.TESTS).document(testId)
        testRef.update("isDemo", isDemo).await()
    }

    override suspend fun updateTestFolder(testId: String, folder: String) {
        val testRef = firestore.collection(DbHelper.Collection.TESTS).document(testId)
        testRef.update("folder", folder).await()
    }

    override suspend fun bulkDeleteTests(testIds: List<String>) {
        if (testIds.isEmpty()) return

        // Split into chunks of 500 max per firestore batch transaction limit
        val chunks = testIds.chunked(500)
        for (chunk in chunks) {
            val batch = firestore.batch()
            for (testId in chunk) {
                // Warning: Bulk delete does not currently recursively delete questions
                // nested under the test to avoid transaction size limits.
                // Full deletion should invoke `deleteTestWithQuestions` iteratively if questions must be wiped.
                val testRef = firestore.collection("tests").document(testId)
                batch.delete(testRef)
            }
            batch.commit().await()
        }
    }
}
