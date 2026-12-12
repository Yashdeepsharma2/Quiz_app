package com.studypur.quizx.live

/**
 * Lifecycle of a live (host-paced) quiz session.
 *
 *   LOBBY        -> participants can join, host hasn't started
 *   IN_QUESTION  -> a question is on screen; players are answering.
 *                   If currentQuestionStartedAt is in the future, clients
 *                   derive a STARTING countdown before answers unlock.
 *   IN_REVEAL    -> question is revealed (correct answer + leaderboard);
 *                   host taps "Next" or the auto-advance timer ticks
 *   ENDED        -> session over; final leaderboard
 *
 * Cancellation is modelled as ENDED with a final state, not a separate enum
 * branch; the host's "End session" button just transitions to ENDED.
 */
enum class LiveSessionStatus {
    LOBBY, IN_QUESTION, IN_REVEAL, ENDED;

    companion object {
        fun parse(raw: String?): LiveSessionStatus = when (raw?.uppercase()) {
            "LOBBY" -> LOBBY
            "IN_QUESTION" -> IN_QUESTION
            "IN_REVEAL" -> IN_REVEAL
            "ENDED" -> ENDED
            else -> LOBBY
        }
    }
}

/**
 * One participant's state, stored at
 * `liveSessions/{sessionId}/participants/{userId}`.
 *
 * `score` is mutated only by `submitLiveAnswer` (server-side). Clients can
 * read their own row freely, but writes are denied by rules — answers go
 * through the Cloud Function which validates and grades.
 */
data class LiveParticipant(
    val userId: String = "",
    val displayName: String = "",
    val joinedAt: Long = 0L,
    val score: Double = 0.0,
    val correctCount: Int = 0,
    val answeredQuestions: Int = 0,
    val lastSeenAt: Long = 0L,
    val left: Boolean = false,
    val avatarUrl: String = ""
)

/**
 * The root session document at `liveSessions/{sessionId}`. Both host and
 * students subscribe to this single doc to drive their UI state machine.
 *
 * `joinCode` is the short user-facing identifier. `questionIds` is the
 * server-chosen sequence (currently the test's full question list in stored
 * order; could be shuffled later). `currentQuestionIndex` is -1 in lobby.
 *
 * `currentQuestionEndsAt` is set by `startLiveSession` / `advanceLiveSession`
 * and used by clients to render the per-question countdown without trusting
 * a local timer for correctness — the server enforces the cutoff.
 */
data class LiveSession(
    val sessionId: String = "",
    val testId: String = "",
    val testTitle: String = "",
    val hostId: String = "",
    val hostDisplayName: String = "",
    val joinCode: String = "",
    val questionIds: List<String> = emptyList(),
    val totalQuestions: Int = 0,
    val perQuestionSeconds: Int = 30,
    val currentQuestionIndex: Int = -1,
    val currentQuestionStartedAt: Long = 0L,
    val currentQuestionEndsAt: Long = 0L,
    val status: String = LiveSessionStatus.LOBBY.name,
    val participantCount: Int = 0,
    val createdAt: Long = 0L,
    val startedAt: Long = 0L,
    val endedAt: Long = 0L,
    /**
     * Per-question host analytics, written by `submitLiveAnswer` server-side.
     * Map keys are stringified question indices ("0", "1", ...) because
     * Firestore map keys must be strings. Used by [LiveHostScreen] to
     * render "Q3 — 18/22 correct (82%)" during the IN_REVEAL phase.
     */
    val questionStats: Map<String, QuestionStats> = emptyMap()
) {
    val statusEnum: LiveSessionStatus get() = LiveSessionStatus.parse(status)

    /** Stats for whichever question the host is currently revealing. */
    fun statsFor(index: Int): QuestionStats? = questionStats[index.toString()]
}

/**
 * Aggregated per-question stats. `accuracy` is a derived 0..100 percent
 * suitable for direct display in the host UI.
 */
data class QuestionStats(
    val attempted: Int = 0,
    val correct: Int = 0
) {
    val accuracy: Int get() = if (attempted == 0) 0 else (correct * 100 / attempted)
}
