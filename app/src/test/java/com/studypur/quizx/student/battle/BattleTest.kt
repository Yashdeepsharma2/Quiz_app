package com.studypur.quizx.student.battle

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BattleTest {

    private fun sampleBattle(p1Outcome: BattleOutcome): Battle = Battle(
        battleId = "b1",
        testId = "t1",
        player1 = BattlePlayer(userId = "alice", score = 8.0),
        player2 = BattlePlayer(userId = "bob", score = 5.0),
        outcomeForPlayer1 = p1Outcome.name,
        status = BattleStatus.COMPLETED.name,
        totalQuestions = 10
    )

    @Test fun `outcomeFor flips WIN to LOSS for player2`() {
        val b = sampleBattle(BattleOutcome.WIN)
        assertThat(b.outcomeFor("alice")).isEqualTo(BattleOutcome.WIN)
        assertThat(b.outcomeFor("bob")).isEqualTo(BattleOutcome.LOSS)
    }

    @Test fun `outcomeFor flips LOSS to WIN for player2`() {
        val b = sampleBattle(BattleOutcome.LOSS)
        assertThat(b.outcomeFor("alice")).isEqualTo(BattleOutcome.LOSS)
        assertThat(b.outcomeFor("bob")).isEqualTo(BattleOutcome.WIN)
    }

    @Test fun `DRAW is symmetric`() {
        val b = sampleBattle(BattleOutcome.DRAW)
        assertThat(b.outcomeFor("alice")).isEqualTo(BattleOutcome.DRAW)
        assertThat(b.outcomeFor("bob")).isEqualTo(BattleOutcome.DRAW)
    }

    @Test fun `forfeit outcomes reflect each player's perspective`() {
        val player1Forfeited = sampleBattle(BattleOutcome.FORFEITED)
        assertThat(player1Forfeited.outcomeFor("alice")).isEqualTo(BattleOutcome.FORFEITED)
        assertThat(player1Forfeited.outcomeFor("bob")).isEqualTo(BattleOutcome.FORFEIT_OTHER)

        val player2Forfeited = sampleBattle(BattleOutcome.FORFEIT_OTHER)
        assertThat(player2Forfeited.outcomeFor("alice")).isEqualTo(BattleOutcome.FORFEIT_OTHER)
        assertThat(player2Forfeited.outcomeFor("bob")).isEqualTo(BattleOutcome.FORFEITED)
    }

    @Test fun `playerFor returns null for non-participant`() {
        val b = sampleBattle(BattleOutcome.WIN)
        assertThat(b.playerFor("eve")).isNull()
        assertThat(b.opponentFor("eve")).isNull()
    }

    @Test fun `playerFor returns matching side`() {
        val b = sampleBattle(BattleOutcome.WIN)
        assertThat(b.playerFor("alice")?.userId).isEqualTo("alice")
        assertThat(b.opponentFor("alice")?.userId).isEqualTo("bob")
    }

    @Test fun `BattleStatus parse is case-insensitive and falls back`() {
        assertThat(BattleStatus.parse("queued")).isEqualTo(BattleStatus.QUEUED)
        assertThat(BattleStatus.parse("In_Progress")).isEqualTo(BattleStatus.IN_PROGRESS)
        assertThat(BattleStatus.parse(null)).isEqualTo(BattleStatus.CANCELLED)
        assertThat(BattleStatus.parse("garbage")).isEqualTo(BattleStatus.CANCELLED)
    }
}
