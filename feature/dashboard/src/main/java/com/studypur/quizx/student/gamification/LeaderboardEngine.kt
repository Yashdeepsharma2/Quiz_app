package com.studypur.quizx.student.gamification

import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.results.ResultRepository
import com.studypur.quizx.data.test.TestRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aggregates results into leaderboard rows.
 *
 * Used to be an `object` reaching into Firestore directly — that made
 * it untestable and hid the cost model from callers. Now it sits on
 * top of [ResultRepository] + [TestRepository] and is injected.
 *
 * Cost model:
 *  - `getGlobalLeaderboard` is O(1) on Firestore — a single ORDER-BY
 *    score + LIMIT 10 query.
 *  - `getBatchLeaderboard` is O(testCount / 30) round-trips because
 *    Firestore caps `whereIn` at 30 ids. For the typical batch with
 *    < 30 tests it's a single query. Past ~300 tests, switch to a
 *    server-side scheduled aggregation.
 */
@Singleton
class LeaderboardEngine @Inject constructor(
    private val results: ResultRepository,
    private val tests: TestRepository
) {

    suspend fun getGlobalLeaderboard(): List<LeaderboardItem> {
        return try {
            results.getTopScores(limit = 50)
                .groupBy { it.userId }
                .mapValues { entry -> entry.value.maxBy { it.score } }
                .values
                .sortedByDescending { it.score }
                .take(10)
                .mapIndexed { index, r ->
                    LeaderboardItem(
                        userId = r.userId,
                        userName = "Student_${r.userId.take(5).uppercase()}",
                        score = r.score,
                        rank = index + 1
                    )
                }
        } catch (e: Exception) {
            Logger.e("LeaderboardEngine", "getGlobalLeaderboard failed", e)
            emptyList()
        }
    }

    suspend fun getBatchLeaderboard(batchId: String): List<LeaderboardItem> {
        return try {
            val testIds = tests.getTestsForBatch(batchId).map { it.testId }
            if (testIds.isEmpty()) return emptyList()

            val rows = results.getResultsForTests(testIds)
            // Sum each user's best attempt per test, then take the top 10.
            val bestPerUserAndTest = rows
                .groupBy { it.userId to it.testId }
                .mapValues { entry -> entry.value.maxBy { it.score } }
                .values
            val totals = bestPerUserAndTest.groupingBy { it.userId }
                .fold(0.0) { acc, r -> acc + r.score }

            totals.entries
                .sortedByDescending { it.value }
                .take(10)
                .mapIndexed { index, entry ->
                    LeaderboardItem(
                        userId = entry.key,
                        userName = "Student_${entry.key.take(5).uppercase()}",
                        score = entry.value,
                        rank = index + 1
                    )
                }
        } catch (e: Exception) {
            Logger.e("LeaderboardEngine", "getBatchLeaderboard failed", e)
            emptyList()
        }
    }
}
