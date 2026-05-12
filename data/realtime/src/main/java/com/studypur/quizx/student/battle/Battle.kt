package com.studypur.quizx.student.battle

/**
 * One side of a 1v1 battle. Stored inline on the parent [Battle] document for
 * cheap atomic reads (single document listener powers the entire arena UI).
 *
 * `score` is computed exclusively server-side by [submitBattleAnswer] —
 * Firestore rules deny client writes to it. `currentAnswerIndex` tracks how
 * many questions the player has answered so the UI can show "waiting for
 * opponent" without revealing the opponent's answer.
 */
data class BattlePlayer(
    val userId: String = "",
    val displayName: String = "",
    val avatarUrl: String = "",
    val score: Double = 0.0,
    val currentAnswerIndex: Int = 0,
    val lastSeenAt: Long = 0L,
    val forfeited: Boolean = false
)

/**
 * Lifecycle of a battle. Drives the screen the user is on:
 *   - QUEUED      -> matchmaking screen (waiting for opponent)
 *   - IN_PROGRESS -> arena
 *   - COMPLETED   -> result
 *   - CANCELLED   -> matchmaking failed (timeout / explicit cancel)
 */
enum class BattleStatus {
    QUEUED, IN_PROGRESS, COMPLETED, CANCELLED;

    companion object {
        fun parse(raw: String?): BattleStatus = when (raw?.uppercase()) {
            "QUEUED" -> QUEUED
            "IN_PROGRESS" -> IN_PROGRESS
            "COMPLETED" -> COMPLETED
            "CANCELLED" -> CANCELLED
            else -> CANCELLED
        }
    }
}

/**
 * Final outcome from the perspective of "player1". The result screen flips this
 * when displayed to player2 (WIN ↔ LOSS). DRAW is symmetric.
 */
enum class BattleOutcome {
    WIN, LOSS, DRAW, FORFEIT_OTHER, FORFEITED, PENDING;

    companion object {
        fun parse(raw: String?): BattleOutcome = when (raw?.uppercase()) {
            "WIN" -> WIN
            "LOSS" -> LOSS
            "DRAW" -> DRAW
            "FORFEIT_OTHER" -> FORFEIT_OTHER
            "FORFEITED" -> FORFEITED
            else -> PENDING
        }
    }
}

/**
 * Top-level battle document at `battles/{battleId}`. Both players subscribe to
 * the same doc; every score / progress update lives in this single snapshot.
 *
 * `questionIds` is the shared, server-chosen sequence — both players see the
 * same questions in the same order. The actual question payloads are read
 * separately from `questions/{questionId}` (existing public docs, no answer key).
 *
 * `outcomeForPlayer1` is the canonical winner field; the client derives the
 * current user's outcome by checking which player they are.
 */
data class Battle(
    val battleId: String = "",
    val testId: String = "",
    /**
     * Denormalised `[player1.userId, player2.userId]` so the BattleHistory
     * screen can issue a single `array-contains` query against the user's
     * id. Firestore can't OR across nested object paths in one query;
     * this top-level array is the cheapest way to back the history view.
     * Battles created before this field was added (legacy docs) won't
     * appear in history; that's acceptable for v1 of the feature.
     */
    val participantUserIds: List<String> = emptyList(),
    val player1: BattlePlayer = BattlePlayer(),
    val player2: BattlePlayer = BattlePlayer(),
    val questionIds: List<String> = emptyList(),
    val totalQuestions: Int = 0,
    val perQuestionSeconds: Int = 30,
    val status: String = BattleStatus.QUEUED.name,
    val createdAt: Long = 0L,
    val startedAt: Long = 0L,
    val completedAt: Long = 0L,
    val outcomeForPlayer1: String = BattleOutcome.PENDING.name
) {
    val statusEnum: BattleStatus get() = BattleStatus.parse(status)
    val outcomeForPlayer1Enum: BattleOutcome get() = BattleOutcome.parse(outcomeForPlayer1)

    fun playerFor(userId: String): BattlePlayer? = when (userId) {
        player1.userId -> player1
        player2.userId -> player2
        else -> null
    }

    fun opponentFor(userId: String): BattlePlayer? = when (userId) {
        player1.userId -> player2
        player2.userId -> player1
        else -> null
    }

    /** Mirrors `outcomeForPlayer1` for whichever player is calling. */
    fun outcomeFor(userId: String): BattleOutcome {
        val p1Outcome = outcomeForPlayer1Enum
        return when (userId) {
            player1.userId -> p1Outcome
            player2.userId -> when (p1Outcome) {
                BattleOutcome.WIN -> BattleOutcome.LOSS
                BattleOutcome.LOSS -> BattleOutcome.WIN
                BattleOutcome.FORFEITED -> BattleOutcome.FORFEIT_OTHER
                BattleOutcome.FORFEIT_OTHER -> BattleOutcome.FORFEITED
                else -> p1Outcome
            }
            else -> BattleOutcome.PENDING
        }
    }
}

/**
 * Queue document at `battleQueue/{userId}`. The `joinBattleQueue` Cloud Function
 * either matches a waiting opponent atomically or inserts this row to wait.
 */
data class BattleQueueEntry(
    val userId: String = "",
    val displayName: String = "",
    val testId: String = "",
    val joinedAt: Long = 0L
)
