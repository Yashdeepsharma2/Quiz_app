package com.studypur.quizx.live

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.SecureScreen

@Composable
fun LiveStudentScreen(
    sessionId: String,
    onClose: () -> Unit,
    viewModel: LiveStudentViewModel = hiltViewModel()
) {
    SecureScreen()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val currentUserId = GetSession.getUserId(context).orEmpty()

    LaunchedEffect(sessionId, currentUserId) {
        viewModel.bind(sessionId, currentUserId)
    }

    val session = state.session
    if (session == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.ui_connecting))
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        StudentHeader(session = session, score = state.me?.score ?: 0.0)
        Spacer(Modifier.height(16.dp))

        when (session.statusEnum) {
            LiveSessionStatus.LOBBY -> StudentLobby(session)
            LiveSessionStatus.IN_QUESTION -> when (state.phase) {
                LiveUiPhase.STARTING -> StudentStarting(state)
                LiveUiPhase.TIME_UP -> StudentTimeUp()
                else -> StudentQuestion(state, viewModel::submit)
            }
            LiveSessionStatus.IN_REVEAL -> StudentReveal(state)
            LiveSessionStatus.ENDED -> StudentEnded(state, onClose)
        }

        Spacer(Modifier.height(16.dp))
        Leaderboard(state.leaderboard, currentUserId = currentUserId)

        if (session.statusEnum != LiveSessionStatus.ENDED) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.leave(onClose) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_leave_session))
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
}

@Composable
private fun StudentHeader(session: LiveSession, score: Double) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(session.testTitle.ifBlank { "Live Quiz" }, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Code: ${session.joinCode}  •  ${session.participantCount} players",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.ui_your_score), style = MaterialTheme.typography.labelSmall)
                Text("${score.toInt()}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun StudentLobby(session: LiveSession) {
    Column {
        Text(stringResource(R.string.ui_waiting_for_the_host_to_start), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${session.totalQuestions} questions queued",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StudentStarting(state: LiveStudentViewModel.UiState) {
    Column {
        Text(stringResource(R.string.ui_starting_soon), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "First question opens in ${LiveStateEngine.formatTimeLeft(state.secondsRemaining)}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun StudentQuestion(
    state: LiveStudentViewModel.UiState,
    onSubmit: (String?) -> Unit
) {
    val s = state.session ?: return
    val q = state.currentQuestion
    val answered = !state.canAnswer

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Question ${s.currentQuestionIndex + 1}/${s.totalQuestions}")
            Text(
                text = LiveStateEngine.formatTimeLeft(state.secondsRemaining),
                color = if (state.secondsRemaining <= 5)
                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = (s.currentQuestionIndex + 1).toFloat() / s.totalQuestions.coerceAtLeast(1),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (!q?.imageUrl.isNullOrBlank()) coil.compose.AsyncImage(q?.imageUrl, null, Modifier.height(140.dp))
                Text(text = q?.questionText.orEmpty(), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (answered) {
            Text(stringResource(R.string.ui_answer_locked_in_waiting_for_others), style = MaterialTheme.typography.bodyMedium)
        } else {
            AnswerButton("A", q?.optionA.orEmpty(), q?.optionAImageUrl.orEmpty(), state.isSubmitting) { onSubmit("A") }
            AnswerButton("B", q?.optionB.orEmpty(), q?.optionBImageUrl.orEmpty(), state.isSubmitting) { onSubmit("B") }
            AnswerButton("C", q?.optionC.orEmpty(), q?.optionCImageUrl.orEmpty(), state.isSubmitting) { onSubmit("C") }
            AnswerButton("D", q?.optionD.orEmpty(), q?.optionDImageUrl.orEmpty(), state.isSubmitting) { onSubmit("D") }
        }
    }
}

@Composable
private fun StudentTimeUp() {
    Column {
        Text(stringResource(R.string.ui_time_s_up), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Waiting for the host to reveal the answer.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StudentReveal(state: LiveStudentViewModel.UiState) {
    Column {
        Text(stringResource(R.string.ui_question_complete), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Waiting for the host to advance...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StudentEnded(state: LiveStudentViewModel.UiState, onClose: () -> Unit) {
    Column {
        Text(stringResource(R.string.ui_session_ended), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        state.let {
            val rank = LiveStateEngine.rankParticipants(it.leaderboard)
                .firstOrNull { row -> row.participant.userId == it.me?.userId }
                ?.rank
            if (rank != null) {
                Text("Your rank: #$rank of ${it.leaderboard.size}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
            }
        }
        Text(
            text = "You finished with ${state.me?.score?.toInt() ?: 0} points " +
                "(${state.me?.correctCount ?: 0} correct).",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.quiz_done))
        }
    }
}

@Composable
private fun AnswerButton(letter: String, text: String, image: String, disabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !disabled && (text.isNotBlank() || image.isNotBlank()),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Text("$letter.  $text")
        if (image.isNotBlank()) coil.compose.AsyncImage(image, letter, Modifier.height(96.dp))
    }
}

@Composable
private fun Leaderboard(rows: List<LiveParticipant>, currentUserId: String) {
    if (rows.isEmpty()) return
    Column {
        Text(stringResource(R.string.cd_leaderboard), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().height(180.dp)) {
            items(LiveStateEngine.rankParticipants(rows)) { ranked ->
                val row = ranked.participant
                val isMe = row.userId == currentUserId
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (row.avatarUrl.isNotBlank()) coil.compose.AsyncImage(row.avatarUrl, null, Modifier.size(28.dp))
                    Text(
                        text = "#${ranked.rank} " + (row.displayName.ifBlank { row.userId.take(6) }) + if (isMe) " (you)" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isMe) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${row.score.toInt()}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
