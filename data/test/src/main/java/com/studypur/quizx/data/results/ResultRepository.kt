package com.studypur.quizx.data.results

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.result.ResultModel
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface ResultRepository {
    suspend fun getResultByAttempt(attemptId: String): ResultModel?
    suspend fun getResultsForUser(userId: String, limit: Long = DEFAULT_PAGE_SIZE): List<ResultModel>

    /**
     * Cursor-based pagination for the user's quiz history: returns up to
     * [limit] results created BEFORE [beforeResultId]. Empty list means
     * end-of-history. Use the last [ResultModel.resultId] in the previous
     * page as the cursor.
     */
    suspend fun loadOlderResultsForUser(
        userId: String,
        beforeResultId: String,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<ResultModel>

    /**
     * Top-N single-attempt scores across the platform. Backs the global
     * leaderboard. Sort is by `score` DESC, ordered by Firestore at the
     * index level so cost stays O(N) on the result-set size, not the
     * collection size.
     */
    suspend fun getTopScores(limit: Long = 10): List<ResultModel>

    /**
     * Results scoped to a set of testIds — used by the per-batch
     * leaderboard which sums per-user scores across all tests in a
     * batch. Caller chunks testIds at 30 (Firestore `whereIn` cap)
     * which we handle internally.
     */
    suspend fun getResultsForTests(testIds: List<String>): List<ResultModel>

    companion object {
        const val DEFAULT_PAGE_SIZE: Long = 50L
    }
}

@Singleton
class ResultRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ResultRepository {

    override suspend fun getResultByAttempt(attemptId: String): ResultModel? {
        val snap = firestore.collection(DbHelper.Collection.RESULTS)
            .whereEqualTo("userId", requireNotNull(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid))
            .whereEqualTo("attemptId", attemptId)
            .limit(1)
            .get()
            .await()
        return snap.documents.firstOrNull()?.toObject(ResultModel::class.java)
    }

    override suspend fun getResultsForUser(userId: String, limit: Long): List<ResultModel> =
        firestore.collection(DbHelper.Collection.RESULTS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .orderBy(DbHelper.Field.CREATED_AT, Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(ResultModel::class.java)

    override suspend fun loadOlderResultsForUser(
        userId: String,
        beforeResultId: String,
        limit: Long
    ): List<ResultModel> {
        val boundary = firestore.collection(DbHelper.Collection.RESULTS)
            .document(beforeResultId).get().await()
        if (!boundary.exists()) return emptyList()
        val snap = firestore.collection(DbHelper.Collection.RESULTS)
            .whereEqualTo(DbHelper.Field.USER_ID, userId)
            .orderBy(DbHelper.Field.CREATED_AT, Query.Direction.DESCENDING)
            .startAfter(boundary)
            .limit(limit)
            .get()
            .await()
        return snap.toObjects(ResultModel::class.java)
    }

    override suspend fun getTopScores(limit: Long): List<ResultModel> =
        firestore.collection("leaderboard")
            .orderBy("score", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(ResultModel::class.java)

    override suspend fun getResultsForTests(testIds: List<String>): List<ResultModel> {
        if (testIds.isEmpty()) return emptyList()
        val out = mutableListOf<ResultModel>()
        // whereIn cap is 30 ids per query — chunk to be safe.
        testIds.chunked(30).forEach { chunk ->
            val snap = firestore.collection("leaderboard")
                .whereIn("testId", chunk)
                .get()
                .await()
            out += snap.toObjects(ResultModel::class.java)
        }
        return out
    }
}
