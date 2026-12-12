package com.studypur.quizx.student.battle

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.SecureScreen

/**
 * The actual battle arena. Shows the current question, both players' live
 * scores + progress, and a shrinking timer. Per-question timeout auto-submits
 * an empty answer (handled inside [BattleArenaViewModel]).
 */
@Composable
fun BattleArenaScreen(
    battleId: String,
    onBattleCompleted: () -> Unit,
    viewModel: BattleArenaViewModel = hiltViewModel()
) {
    SecureScreen()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val currentUserId = GetSession.getUserId(context).orEmpty()

    LaunchedEffect(battleId, currentUserId) {
        viewModel.bind(battleId, currentUserId)
    }
    LaunchedEffect(state.isCompleted) {
        if (state.isCompleted) onBattleCompleted()
    }

    var showForfeitDialog by remember { mutableStateOf(false) }
    val battle = state.battle
    val you = state.you
    val opponent = state.opponent
    val question = state.currentQuestion
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    if (battle == null || you == null || opponent == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.ui_connecting), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PlayerHeader(label = "You", player = you, modifier = Modifier.weight(1f))
            Spacer(Modifier.fillMaxWidth(0.04f))
            PlayerHeader(label = "Opponent", player = opponent, modifier = Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))

        // Progress bar across the test based on the player's progress.
        LinearProgressIndicator(
            progress = (state.currentQuestionIndex.toFloat() / battle.totalQuestions.coerceAtLeast(1)),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
        )

        Spacer(Modifier.height(24.dp))

        if (question == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.ui_waiting_for_results))
            }
            return@Column
        }

        Text(
            text = "Question ${state.currentQuestionIndex + 1} of ${battle.totalQuestions}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Time: ${state.secondsRemainingForCurrent}s",
            style = MaterialTheme.typography.labelLarge,
            color = if (state.secondsRemainingForCurrent <= 5)
                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(12.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (question.imageUrl.isNotBlank()) coil.compose.AsyncImage(question.imageUrl, null, Modifier.height(140.dp))
                Text(
                    text = question.questionText,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Confirm-strength feedback on every answer tap — battles
        // commit on first tap with no review step, so each tap is a
        // "yes I'm sure" action and deserves the stronger pulse +
        // click sound.
        val onAnswer: (String) -> Unit = { letter ->
            com.studypur.quizx.ui.feedback.Feedback.confirmPulse(haptics)
            com.studypur.quizx.ui.feedback.Feedback.playClick(context)
            viewModel.submit(letter)
        }
        AnswerOption("A", question.optionA, question.optionAImageUrl, enabled = !state.isSubmitting) { onAnswer("A") }
        AnswerOption("B", question.optionB, question.optionBImageUrl, enabled = !state.isSubmitting) { onAnswer("B") }
        AnswerOption("C", question.optionC, question.optionCImageUrl, enabled = !state.isSubmitting) { onAnswer("C") }
        AnswerOption("D", question.optionD, question.optionDImageUrl, enabled = !state.isSubmitting) { onAnswer("D") }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { showForfeitDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.ui_forfeit))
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

    if (showForfeitDialog) {
        AlertDialog(
            onDismissRequest = { showForfeitDialog = false },
            title = { Text(stringResource(R.string.ui_forfeit_battle_confirm)) },
            text = { Text(stringResource(R.string.ui_you_will_lose_this_match_coins_won_t_be_awarded)) },
            confirmButton = {
                TextButton(onClick = {
                    showForfeitDialog = false
                    viewModel.forfeit()
                }) { Text(stringResource(R.string.ui_forfeit)) }
            },
            dismissButton = {
                TextButton(onClick = { showForfeitDialog = false }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }
}

@Composable
private fun PlayerHeader(label: String, player: BattlePlayer, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = player.displayName.ifBlank { player.userId.take(6) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Score: ${player.score.toInt()}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Q ${player.currentAnswerIndex}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AnswerOption(
    letter: String,
    text: String,
    image: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled && (text.isNotBlank() || image.isNotBlank()),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text("$letter.  $text")
        if (image.isNotBlank()) coil.compose.AsyncImage(image, letter, Modifier.height(96.dp))
    }
}
