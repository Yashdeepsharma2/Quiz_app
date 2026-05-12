package com.studypur.quizx.data.battle

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.config.FirebaseConfig
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.student.battle.Battle
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Bridges the battle UI to Firestore + Cloud Functions.
 *
 * Reads come straight from Firestore via a snapshot listener so both players
 * see score updates instantly. Writes (matchmaking, answers, forfeit) go
 * through Cloud Functions so the score logic and answer keys stay server-side.
 */
interface BattleRepository {
    suspend fun joinQueue(testId: String, displayName: String): JoinQueueResult
    suspend fun cancelQueue()
    suspend fun getBattleStatus(battleId: String): BattleStatusResult
    suspend fun getBattleScore(battleId: String): BattleScoreResult
    fun observeBattle(battleId: String): Flow<Battle?>
    suspend fun fetchQuestions(questionIds: List<String>): List<Question>
    suspend fun submitAnswer(battleId: String, questionIndex: Int, selectedAnswer: String?)
    suspend fun forceSubmitAttempt(battleId: String, questionIndex: Int)
    suspend fun forfeit(battleId: String)

    /**
     * Past battles the user participated in, most recent first. Backed by
     * the denormalised `participantUserIds` array on each battle doc
     * (battles created before that field shipped don't appear here).
     * Caps at [DEFAULT_PAGE_SIZE] entries; pagination is one-shot for v1
     * because the typical user has well under 50 battles.
     */
    suspend fun getMyBattleHistory(
        userId: String,
        limit: Long = DEFAULT_PAGE_SIZE
    ): List<Battle>

    companion object {
        const val DEFAULT_PAGE_SIZE: Long = 50L
    }
}

data class JoinQueueResult(val matched: Boolean, val battleId: String?)

data class BattleStatusResult(
    val battleId: String,
    val status: String,
    val currentAnswerIndex: Int,
    val opponentAnswerIndex: Int,
    val totalQuestions: Int,
    val completedAt: Long,
    val outcomeForPlayer1: String
)

data class BattleScoreRow(
    val userId: String,
    val score: Double,
    val currentAnswerIndex: Int
)

data class BattleScoreResult(
    val battleId: String,
    val player1: BattleScoreRow,
    val player2: BattleScoreRow
)

@Singleton
class BattleRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : BattleRepository {

    override suspend fun joinQueue(testId: String, displayName: String): JoinQueueResult {
        val payload = mapOf(
            "testId" to testId,
            "displayName" to displayName
        )
        val result = functions.getHttpsCallable(FirebaseConfig.Function.JOIN_BATTLE_QUEUE).call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: emptyMap()
        return JoinQueueResult(
            matched = (data["matched"] as? Boolean) == true,
            battleId = data["battleId"] as? String
        )
    }

    override suspend fun cancelQueue() {
        runCatching {
            functions.getHttpsCallable(FirebaseConfig.Function.CANCEL_BATTLE_QUEUE).call(emptyMap<String, Any?>()).await()
        }
        // Cancel is best-effort: if it fails, server-side TTL or the next match
        // attempt will reconcile.
    }

    override suspend fun getBattleStatus(battleId: String): BattleStatusResult {
        val result = functions.getHttpsCallable(FirebaseConfig.Function.GET_BATTLE_STATUS)
            .call(mapOf("battleId" to battleId)).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: emptyMap()
        return BattleStatusResult(
            battleId = data["battleId"] as? String ?: battleId,
            status = data["status"] as? String ?: "CANCELLED",
            currentAnswerIndex = (data["currentAnswerIndex"] as? Number)?.toInt() ?: 0,
            opponentAnswerIndex = (data["opponentAnswerIndex"] as? Number)?.toInt() ?: 0,
            totalQuestions = (data["totalQuestions"] as? Number)?.toInt() ?: 0,
            completedAt = (data["completedAt"] as? Number)?.toLong() ?: 0L,
            outcomeForPlayer1 = data["outcomeForPlayer1"] as? String ?: "PENDING"
        )
    }

    override suspend fun getBattleScore(battleId: String): BattleScoreResult {
        val result = functions.getHttpsCallable(FirebaseConfig.Function.GET_BATTLE_SCORE)
            .call(mapOf("battleId" to battleId)).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST")
        fun row(raw: Any?): BattleScoreRow {
            val map = raw as? Map<String, Any?> ?: emptyMap()
            return BattleScoreRow(
                userId = map["userId"] as? String ?: "",
                score = (map["score"] as? Number)?.toDouble() ?: 0.0,
                currentAnswerIndex = (map["currentAnswerIndex"] as? Number)?.toInt() ?: 0
            )
        }
        return BattleScoreResult(
            battleId = data["battleId"] as? String ?: battleId,
            player1 = row(data["player1"]),
            player2 = row(data["player2"])
        )
    }

    override fun observeBattle(battleId: String): Flow<Battle?> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(BATTLES).document(battleId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.toObject(Battle::class.java))
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun fetchQuestions(questionIds: List<String>): List<Question> {
        if (questionIds.isEmpty()) return emptyList()
        // `whereIn` caps at 30 ids per query. Battles default to 10 questions
        // so a single chunk is fine; loop just in case the cap is raised later
        // or we increase the question count.
        val byId = mutableMapOf<String, Question>()
        questionIds.chunked(30).forEach { chunk ->
            val snap = firestore.collection("questions")
                .whereIn("questionId", chunk)
                .get()
                .await()
            snap.toObjects(Question::class.java).forEach { byId[it.questionId] = it }
        }
        // Preserve the server-shuffled order from `questionIds`.
        return questionIds.mapNotNull { byId[it] }
    }

    override suspend fun submitAnswer(battleId: String, questionIndex: Int, selectedAnswer: String?) {
        val payload = mapOf(
            "battleId" to battleId,
            "questionIndex" to questionIndex,
            "selectedAnswer" to (selectedAnswer ?: "")
        )
        functions.getHttpsCallable(FirebaseConfig.Function.SUBMIT_BATTLE_ANSWER).call(payload).await()
    }

    override suspend fun forceSubmitAttempt(battleId: String, questionIndex: Int) {
        val payload = mapOf(
            "battleId" to battleId,
            "questionIndex" to questionIndex
        )
        functions.getHttpsCallable(FirebaseConfig.Function.FORCE_SUBMIT_BATTLE_ATTEMPT).call(payload).await()
    }

    override suspend fun forfeit(battleId: String) {
        val payload = mapOf("battleId" to battleId)
        functions.getHttpsCallable(FirebaseConfig.Function.FORFEIT_BATTLE).call(payload).await()
    }

    override suspend fun getMyBattleHistory(userId: String, limit: Long): List<Battle> {
        if (userId.isBlank()) return emptyList()
        return firestore.collection(BATTLES)
            .whereArrayContains("participantUserIds", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(Battle::class.java)
    }

    private companion object {
        const val BATTLES = "battles"
    }
}
