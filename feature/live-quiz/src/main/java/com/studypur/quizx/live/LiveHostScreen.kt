package com.studypur.quizx.live

import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun LiveHostScreen(
    sessionId: String,
    onClose: () -> Unit,
    viewModel: LiveHostViewModel = hiltViewModel()
) {
    LaunchedEffect(sessionId) { viewModel.bind(sessionId) }
    val state by viewModel.state.collectAsState()
    val session = state.session
    var showEndDialog by remember { mutableStateOf(false) }

    if (session == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.ui_loading_session))
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        // Header — join code prominent so the host can read it out / show it
        // on a screen for the room.
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Join code",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = session.joinCode,
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "${session.participantCount} player${if (session.participantCount == 1) "" else "s"} joined",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        when (session.statusEnum) {
            LiveSessionStatus.LOBBY -> HostLobby(state, onStart = viewModel::start)
            LiveSessionStatus.IN_QUESTION -> when (state.phase) {
                LiveUiPhase.STARTING -> HostStarting(state)
                else -> HostQuestion(state, onAdvance = viewModel::advance)
            }
            LiveSessionStatus.IN_REVEAL -> HostReveal(state, onAdvance = viewModel::advance)
            LiveSessionStatus.ENDED -> HostEnded(state, onClose = onClose)
        }

        Spacer(Modifier.height(16.dp))

        if (session.statusEnum != LiveSessionStatus.ENDED) {
            OutlinedButton(
                onClick = { showEndDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_end_session))
            }
        }

        if (state.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text(stringResource(R.string.ui_end_session_confirm)) },
            text = { Text(stringResource(R.string.ui_players_will_see_the_final_leaderboard_this_cannot)) },
            confirmButton = {
                TextButton(onClick = {
                    showEndDialog = false
                    viewModel.end()
                }) { Text(stringResource(R.string.ui_end)) }
            },
            dismissButton = {
                TextButton(onClick = { showEndDialog = false }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }
}

@Composable
private fun HostLobby(state: LiveHostViewModel.UiState, onStart: () -> Unit) {
    Column {
        Text(
            text = "Waiting for players...",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Tap Start when everyone has joined. ${state.questions.size} questions queued.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onStart,
            enabled = !state.isWorking && (state.session?.participantCount ?: 0) > 0,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.ui_start_session))
        }
    }
}

@Composable
private fun HostStarting(state: LiveHostViewModel.UiState) {
    Column {
        Text(stringResource(R.string.ui_live_quiz_starting), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Question 1 unlocks in ${LiveStateEngine.formatTimeLeft(state.secondsRemaining)}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(8.dp))
        Leaderboard(state.leaderboard)
    }
}

@Composable
private fun HostQuestion(state: LiveHostViewModel.UiState, onAdvance: () -> Unit) {
    val s = state.session ?: return
    val q = state.currentQuestion
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Question ${s.currentQuestionIndex + 1}/${s.totalQuestions}")
            Text(LiveStateEngine.formatTimeLeft(state.secondsRemaining))
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = (s.currentQuestionIndex + 1).toFloat() / s.totalQuestions.coerceAtLeast(1),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (!q?.imageUrl.isNullOrBlank()) coil.compose.AsyncImage(q?.imageUrl, null, Modifier.height(140.dp))
                Text(
                    text = q?.questionText.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.ui_players_answering_live_scores_below), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(8.dp))
        Leaderboard(state.leaderboard)

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onAdvance,
            enabled = !state.isWorking && state.phase == LiveUiPhase.TIME_UP,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state.phase == LiveUiPhase.TIME_UP) "Reveal answer" else "Reveal when timer ends")
        }
    }
}

@Composable
private fun HostReveal(state: LiveHostViewModel.UiState, onAdvance: () -> Unit) {
    val s = state.session ?: return
    Column {
        Text(
            text = "Revealing question ${s.currentQuestionIndex + 1}",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(8.dp))

        // Live per-question stats from the session doc; written by
        // `submitLiveAnswer` so they're already up-to-date by the time
        // the host taps "Reveal".
        val stats = s.statsFor(s.currentQuestionIndex)
        if (stats != null && stats.attempted > 0) {
            QuestionStatsCard(stats, s.participantCount)
            Spacer(Modifier.height(12.dp))
        }

        Text(
            text = "Top players this round:",
            style = MaterialTheme.typography.bodyMedium
        )
        Leaderboard(state.leaderboard)
        Spacer(Modifier.height(16.dp))
        val isLast = s.currentQuestionIndex >= s.totalQuestions - 1
        Button(
            onClick = onAdvance,
            enabled = !state.isWorking,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isLast) "Finish session" else "Next question")
        }
    }
}

@Composable
private fun HostEnded(state: LiveHostViewModel.UiState, onClose: () -> Unit) {
    val s = state.session ?: return
    Column {
        Text(stringResource(R.string.ui_session_ended), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))

        // Aggregated post-session view: average accuracy across questions
        // that were actually attempted, plus a compact per-question
        // strip so the host can see at a glance which questions tripped
        // students up. Helps with future-test calibration.
        if (s.questionStats.isNotEmpty()) {
            SessionAnalyticsBlock(s)
            Spacer(Modifier.height(12.dp))
        }

        Text(stringResource(R.string.ui_final_leaderboard), style = MaterialTheme.typography.bodyMedium)
        Leaderboard(state.leaderboard)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.quiz_done))
        }
    }
}

@Composable
private fun QuestionStatsCard(stats: QuestionStats, totalParticipants: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "${stats.correct} of ${stats.attempted} correct",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${stats.accuracy}% accuracy" +
                    if (totalParticipants > 0) " · ${stats.attempted}/$totalParticipants answered" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SessionAnalyticsBlock(session: LiveSession) {
    // Keep ordering stable (Q1, Q2, ...) — Firestore map iteration
    // doesn't guarantee insertion order so we sort by integer key.
    val ordered = remember(session.questionStats) {
        session.questionStats.entries
            .mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }
            .sortedBy { it.first }
    }
    val attempted = ordered.sumOf { it.second.attempted }
    val correct = ordered.sumOf { it.second.correct }
    val avgAccuracy = if (attempted == 0) 0 else (correct * 100 / attempted)

    Column {
        Text(
            text = "Average accuracy: $avgAccuracy%",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        ordered.forEach { (idx, qs) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Q${idx + 1}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${qs.correct}/${qs.attempted} · ${qs.accuracy}%",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun Leaderboard(rows: List<LiveParticipant>) {
    if (rows.isEmpty()) {
        Text(
            text = "No scores yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().height(220.dp)) {
        items(LiveStateEngine.rankParticipants(rows)) { ranked ->
            val row = ranked.participant
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (row.avatarUrl.isNotBlank()) coil.compose.AsyncImage(row.avatarUrl, null, Modifier.size(28.dp))
                Text("#${ranked.rank} ${row.displayName.ifBlank { row.userId.take(6) }}")
                Text("${row.score.toInt()}")
            }
        }
    }
}
