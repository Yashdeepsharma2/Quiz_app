package com.studypur.quizx.live

enum class LiveUiPhase {
    LOBBY, STARTING, IN_QUESTION, TIME_UP, IN_REVEAL, ENDED
}

data class LiveComputedState(
    val phase: LiveUiPhase,
    val secondsUntilStart: Int = 0,
    val secondsRemaining: Int = 0,
    val canAnswer: Boolean = false
)

data class LiveLeaderboardRow(
    val participant: LiveParticipant,
    val rank: Int
)

object LiveStateEngine {
    fun compute(
        session: LiveSession?,
        participant: LiveParticipant?,
        nowMs: Long = System.currentTimeMillis()
    ): LiveComputedState {
        if (session == null) return LiveComputedState(LiveUiPhase.LOBBY)
        return when (session.statusEnum) {
            LiveSessionStatus.LOBBY -> LiveComputedState(LiveUiPhase.LOBBY)
            LiveSessionStatus.IN_REVEAL -> LiveComputedState(LiveUiPhase.IN_REVEAL)
            LiveSessionStatus.ENDED -> LiveComputedState(LiveUiPhase.ENDED)
            LiveSessionStatus.IN_QUESTION -> computeQuestionState(session, participant, nowMs)
        }
    }

    private fun computeQuestionState(
        session: LiveSession,
        participant: LiveParticipant?,
        nowMs: Long
    ): LiveComputedState {
        val startsAt = session.currentQuestionStartedAt
        val endsAt = session.currentQuestionEndsAt
        if (startsAt > nowMs) {
            return LiveComputedState(
                phase = LiveUiPhase.STARTING,
                secondsUntilStart = ((startsAt - nowMs) / 1000L).toInt().coerceAtLeast(0)
            )
        }
        val remaining = ((endsAt - nowMs) / 1000L).toInt().coerceAtLeast(0)
        if (remaining <= 0) {
            return LiveComputedState(phase = LiveUiPhase.TIME_UP)
        }
        val answered = participant?.answeredQuestions ?: 0
        return LiveComputedState(
            phase = LiveUiPhase.IN_QUESTION,
            secondsRemaining = remaining,
            canAnswer = participant?.left != true && answered <= session.currentQuestionIndex
        )
    }

    fun rankParticipants(participants: List<LiveParticipant>): List<LiveLeaderboardRow> =
        participants
            .sortedWith(
                compareByDescending<LiveParticipant> { it.score }
                    .thenByDescending { it.correctCount }
                    .thenByDescending { it.answeredQuestions }
                    .thenBy { it.joinedAt }
            )
            .mapIndexed { index, participant ->
                LiveLeaderboardRow(participant = participant, rank = index + 1)
            }

    fun formatTimeLeft(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        if (safe == 0) return "Time's up"
        val minutes = safe / 60
        val secs = safe % 60
        return if (minutes > 0) {
            "${minutes}m ${secs.toString().padStart(2, '0')}s"
        } else {
            "${secs}s"
        }
    }
}
