package com.studypur.quizx.student.battle

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.data.battle.BattleRepository
import javax.inject.Inject
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class BattleResultViewModel @Inject constructor(
    private val repo: BattleRepository
) : ViewModel() {

    data class UiState(val battle: Battle? = null, val isLoading: Boolean = true)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun bind(battleId: String) {
        viewModelScope.launch {
            repo.observeBattle(battleId).collect { battle ->
                _state.update { it.copy(battle = battle, isLoading = false) }
            }
        }
    }
}

@Composable
fun BattleResultScreen(
    battleId: String,
    onPlayAgain: () -> Unit,
    onClose: () -> Unit,
    viewModel: BattleResultViewModel = hiltViewModel()
) {
    LaunchedEffect(battleId) { viewModel.bind(battleId) }
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val currentUserId = GetSession.getUserId(context).orEmpty()

    val battle = state.battle
    if (state.isLoading || battle == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.ui_loading_result))
        }
        return
    }

    val outcome = battle.outcomeFor(currentUserId)
    val you = battle.playerFor(currentUserId)
    val opponent = battle.opponentFor(currentUserId)
    val (heading, color) = when (outcome) {
        BattleOutcome.WIN, BattleOutcome.FORFEIT_OTHER -> "You won" to MaterialTheme.colorScheme.primary
        BattleOutcome.LOSS, BattleOutcome.FORFEITED -> "You lost" to MaterialTheme.colorScheme.error
        BattleOutcome.DRAW -> "Draw" to MaterialTheme.colorScheme.tertiary
        BattleOutcome.PENDING -> "Pending" to MaterialTheme.colorScheme.onSurface
    }

    // One-shot success/failure tone keyed off the resolved outcome
    // so it fires exactly once per battle result load. PENDING means
    // the battle isn't finished yet — silent in that case so we don't
    // play a tone on a stale state during reconnection.
    LaunchedEffect(outcome) {
        when (outcome) {
            BattleOutcome.WIN, BattleOutcome.FORFEIT_OTHER ->
                com.studypur.quizx.ui.feedback.Feedback.playSuccess(context)
            BattleOutcome.LOSS, BattleOutcome.FORFEITED ->
                com.studypur.quizx.ui.feedback.Feedback.playFailure(context)
            BattleOutcome.DRAW, BattleOutcome.PENDING -> Unit
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        Text(
            text = heading,
            style = MaterialTheme.typography.displaySmall,
            color = color,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        BattlePlayerAvatar(avatarUrl = you?.avatarUrl.orEmpty(), size = 32.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.ui_you))
                    }
                    Text("${you?.score?.toInt() ?: 0}")
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        BattlePlayerAvatar(avatarUrl = opponent?.avatarUrl.orEmpty(), size = 32.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(opponent?.displayName?.ifBlank { "Opponent" } ?: "Opponent")
                    }
                    Text("${opponent?.score?.toInt() ?: 0}")
                }
            }
        }

        Spacer(Modifier.height(32.dp))

        Button(onClick = onPlayAgain, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_play_again))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.quiz_done))
        }
    }
}
