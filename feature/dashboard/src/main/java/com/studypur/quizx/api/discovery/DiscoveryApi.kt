package com.studypur.quizx.api.discovery

import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.creator.quiz.TestModel
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlin.math.ln
import kotlin.math.max
import kotlinx.coroutines.tasks.await

object DiscoveryApi {
    private val db = FirebaseFirestore.getInstance()

    suspend fun getTrendingBatches(limit: Long = 5): List<Batch> {
        return try {
            val snapshot = db.collection("batches")
                .orderBy("purchaseCount", Query.Direction.DESCENDING)
                .limit(limit)
                .get()
                .await()
            snapshot.toObjects(Batch::class.java)
        } catch (e: Exception) {
            Logger.e("DiscoveryApi", "getTrendingBatches failed", e)
            emptyList()
        }
    }

    suspend fun getTrendingTests(limit: Long = 5): List<TestModel> {
        return try {
            val snapshot = db.collection("tests")
                .orderBy("attemptCount", Query.Direction.DESCENDING)
                .limit(limit)
                .get()
                .await()
            snapshot.toObjects(TestModel::class.java)
        } catch (e: Exception) {
            Logger.e("DiscoveryApi", "getTrendingTests failed", e)
            emptyList()
        }
    }

    /**
     * Multi-signal recommender. Replaces the prior "use the first enrolled
     * batch's examName" heuristic with a scored ranking over a larger
     * candidate pool.
     *
     * Signals (per candidate):
     *   examMatch — weighted exam-name overlap with the user's enrolment
     *               history. A user enrolled in 3 SSC + 1 Banking batches
     *               gets SSC=0.75, Banking=0.25 as the preference vector.
     *   popularity — log-scaled purchaseCount so a megahit doesn't
     *               dominate every recommendation list.
     *   recency — exponential decay over days-since-publish so brand-new
     *               batches get a small lift even before they accumulate
     *               purchases.
     *
     * The candidate pool is the most-recent 50 batches in the user's
     * preferred exam (when known) plus a popularity-sorted top-30 from
     * the rest. Already-enrolled and zero-priced free batches that the
     * user already owns are filtered out before scoring.
     *
     * If the user has zero enrolments we fall back to popularity, not
     * recency, because new accounts benefit more from "what others
     * actually buy" than from "the latest upload".
     */
    suspend fun getRecommendedBatches(userId: String, limit: Long = 5): List<Batch> {
        return try {
            val enrolledIds = fetchEnrolledBatchIds(userId)
            if (enrolledIds.isEmpty()) {
                // Cold-start: surface the popularity-ranked top-N. The
                // homepage already shows latest separately, so doubling
                // up on recency here would be redundant.
                return getTrendingBatches(limit)
            }

            // Build the user's exam preference vector from ALL their
            // enrolments, not just the first. We chunk the whereIn lookup
            // because Firestore caps it at 30 ids per query.
            val enrolledBatches = enrolledIds.chunked(MAX_WHERE_IN)
                .flatMap { chunk ->
                    db.collection("batches")
                        .whereIn("__name__", chunk)
                        .get()
                        .await()
                        .toObjects(Batch::class.java)
                }
            val examPreferences = buildExamPreferenceVector(enrolledBatches)

            // Pull a generous candidate pool. The mix of exam-match +
            // popularity reads keeps the budget at 2 queries even with
            // a strong exam preference.
            val preferredExam = examPreferences.maxByOrNull { it.value }?.key
            val candidates = mutableMapOf<String, Batch>()

            if (preferredExam != null) {
                db.collection("batches")
                    .whereEqualTo("examName", preferredExam)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(50)
                    .get()
                    .await()
                    .toObjects(Batch::class.java)
                    .forEach { candidates[it.batchId] = it }
            }
            db.collection("batches")
                .orderBy("purchaseCount", Query.Direction.DESCENDING)
                .limit(30)
                .get()
                .await()
                .toObjects(Batch::class.java)
                .forEach { candidates.putIfAbsent(it.batchId, it) }

            // Filter then score.
            val now = System.currentTimeMillis()
            val ranked = candidates.values
                .asSequence()
                .filter { it.batchId !in enrolledIds }
                .map { it to scoreBatch(it, examPreferences, now) }
                .sortedByDescending { it.second }
                .map { it.first }
                .take(limit.toInt())
                .toList()
            ranked
        } catch (e: Exception) {
            Logger.e("DiscoveryApi", "getRecommendedBatches failed", e)
            emptyList()
        }
    }

    private suspend fun fetchEnrolledBatchIds(userId: String): Set<String> {
        val enrollments = db.collection("enrollments")
            .whereEqualTo("userId", userId)
            .get()
            .await()
        return enrollments.documents.mapNotNull { it.getString("batchId") }.toSet()
    }

    /**
     * Builds a map of examName -> normalised weight from the user's
     * enrolment history. Sum of weights equals 1.0 when at least one
     * batch has an examName, otherwise the map is empty.
     */
    internal fun buildExamPreferenceVector(enrolledBatches: List<Batch>): Map<String, Double> {
        val counts = enrolledBatches
            .mapNotNull { it.examName.takeIf { e -> e.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
        if (counts.isEmpty()) return emptyMap()
        val total = counts.values.sum().toDouble()
        return counts.mapValues { it.value / total }
    }

    /**
     * Composite score in roughly the [0, 5] range. Weights chosen so an
     * exact-exam match + reasonable popularity beats a pure popularity
     * pick, but a runaway megahit in a different exam can still surface.
     */
    internal fun scoreBatch(
        batch: Batch,
        examPreferences: Map<String, Double>,
        now: Long
    ): Double {
        val examWeight = examPreferences[batch.examName] ?: 0.0
        val popularity = ln(1.0 + max(0, batch.purchaseCount).toDouble())
        // Recency: linear lift for the first 30 days, capped at 1.0.
        // `createdAt` is a Firestore @ServerTimestamp Date — null on
        // freshly-written client docs that haven't round-tripped yet,
        // in which case we treat the batch as brand-new.
        val createdAtMs = batch.createdAt?.time ?: now
        val ageDays = ((now - createdAtMs).coerceAtLeast(0L)) / MS_PER_DAY
        val recency = (1.0 - (ageDays / 30.0)).coerceIn(0.0, 1.0)

        return EXAM_WEIGHT * examWeight +
            POPULARITY_WEIGHT * popularity +
            RECENCY_WEIGHT * recency
    }

    private const val EXAM_WEIGHT = 3.0
    private const val POPULARITY_WEIGHT = 0.5
    private const val RECENCY_WEIGHT = 0.5
    private const val MS_PER_DAY: Long = 24L * 60L * 60L * 1000L
    private const val MAX_WHERE_IN: Int = 30
}
