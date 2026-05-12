package com.studypur.quizx.data.enrollments

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.common.Logger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface EnrollmentRepository {
    /** Returns batchIds the user is enrolled in. */
    suspend fun getEnrolledBatchIds(userId: String): List<String>
    /** O(1) check using the deterministic doc id `${userId}_${batchId}`. */
    suspend fun isEnrolledIn(userId: String, batchId: String): Boolean
    /** Tests the user has bought (separate from batches). */
    suspend fun getAccessedTestIds(userId: String): List<String>
    /**
     * Course-progress fraction in `[0, 1]` for a user × batch pair.
     * Returns `0f` when the doc is absent or hasn't been initialised
     * with `completedCount` / `totalContentCount` yet.
     *
     * Both fields are server-authored (incremented when content is
     * marked watched / read); the client only reads them.
     */
    suspend fun getCourseProgress(userId: String, batchId: String): Float
}

@Singleton
class EnrollmentRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : EnrollmentRepository {

    override suspend fun getEnrolledBatchIds(userId: String): List<String> {
        val snap = firestore.collection(DbHelper.Collection.ENROLLMENTS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .get()
            .await()
        return snap.documents.mapNotNull { it.getString(DbHelper.Field.BATCH_ID) }
    }

    override suspend fun isEnrolledIn(userId: String, batchId: String): Boolean {
        // Uses the deterministic id introduced by `enrollFreeBatch` /
        // `verifyPayment` so this is a single doc read instead of a query.
        val ref = firestore.collection(DbHelper.Collection.ENROLLMENTS)
            .document("${userId}_${batchId}")
        return ref.get().await().exists()
    }

    override suspend fun getAccessedTestIds(userId: String): List<String> {
        val snap = firestore.collection(DbHelper.Collection.TEST_ACCESS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .get()
            .await()
        return snap.documents.mapNotNull { it.getString(DbHelper.Field.TEST_ID) }
    }

    override suspend fun getCourseProgress(userId: String, batchId: String): Float {
        return try {
            // Single doc read via the deterministic enrollment id —
            // matches the pattern in `isEnrolledIn`. Avoids the
            // legacy two-clause query the standalone tracker used.
            val ref = firestore.collection(DbHelper.Collection.ENROLLMENTS)
                .document("${userId}_$batchId")
            val snap = ref.get().await()
            if (!snap.exists()) return 0f
            val completed = snap.getLong("completedCount") ?: 0L
            val total = snap.getLong("totalContentCount") ?: 0L
            if (total > 0L) (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            else 0f
        } catch (e: Exception) {
            Logger.e("EnrollmentRepo", "computeProgress failed", e)
            0f
        }
    }
}
