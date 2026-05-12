package com.studypur.quizx.student.battle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.Utils
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Lists the user's past battles, most recent first. The user's outcome
 * (WIN / LOSS / DRAW / FORFEITED) is computed via [Battle.outcomeFor]
 * because the canonical `outcomeForPlayer1` is from player1's perspective.
 *
 * Backed by `participantUserIds`-array-contains query so a single index
 * + single round-trip drives the list. Battles created before that field
 * shipped don't appear here; documented as v1 limitation.
 */
@Composable
fun BattleHistoryScreen(
    onBattleClick: (String) -> Unit = {},
    viewModel: BattleHistoryViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()

    when {
        state.isLoading -> LoadingState()
        state.error != null && state.battles.isEmpty() -> ErrorState(
            title = "Couldn't load battle history",
            description = state.error?.message,
            onRetry = { viewModel.load(userId) }
        )
        state.battles.isEmpty() -> EmptyState(
            title = "No battles yet",
            description = "Battles you play with another student will show up here."
        )
        else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            items(state.battles, key = { it.battleId }) { battle ->
                BattleHistoryRow(
                    battle = battle,
                    currentUserId = userId,
                    onClick = { onBattleClick(battle.battleId) }
                )
            }
        }
    }
}

@Composable
private fun BattleHistoryRow(
    battle: Battle,
    currentUserId: String,
    onClick: () -> Unit
) {
    val outcome = battle.outcomeFor(currentUserId)
    val opponent = battle.opponentFor(currentUserId)
    val you = battle.playerFor(currentUserId)
    // Outcome → container colour. Wins use primary so they pop visually;
    // losses use error tone so the user can quickly scan their record.
    val containerColor = when (outcome) {
        BattleOutcome.WIN -> MaterialTheme.colorScheme.primaryContainer
        BattleOutcome.LOSS -> MaterialTheme.colorScheme.errorContainer
        BattleOutcome.DRAW -> MaterialTheme.colorScheme.tertiaryContainer
        BattleOutcome.FORFEITED -> MaterialTheme.colorScheme.errorContainer
        BattleOutcome.FORFEIT_OTHER -> MaterialTheme.colorScheme.primaryContainer
        BattleOutcome.PENDING -> MaterialTheme.colorScheme.surfaceVariant
    }
    val outcomeLabel = when (outcome) {
        BattleOutcome.WIN -> "Won"
        BattleOutcome.LOSS -> "Lost"
        BattleOutcome.DRAW -> "Draw"
        BattleOutcome.FORFEITED -> "You forfeited"
        BattleOutcome.FORFEIT_OTHER -> "Opponent forfeited"
        BattleOutcome.PENDING -> "In progress"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = outcomeLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (battle.completedAt > 0) {
                    Text(
                        text = Utils.relativeTime(battle.completedAt),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BattlePlayerAvatar(
                    avatarUrl = opponent?.avatarUrl.orEmpty(),
                    size = 32.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "vs ${opponent?.displayName.orEmpty().ifBlank { "Opponent" }}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Score: ${you?.score?.toInt() ?: 0} – ${opponent?.score?.toInt() ?: 0}",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * Circular battle-player avatar with Person-icon fallback for users
 * who haven't uploaded a photo. Used by BattleHistory + BattleArena +
 * BattleResult so the visual treatment stays consistent across the
 * three battle screens. Module-internal so the sibling battle screens
 * can reuse it without re-implementing.
 */
@Composable
internal fun BattlePlayerAvatar(
    avatarUrl: String,
    size: Dp = 40.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (avatarUrl.isNotBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        modifier = Modifier.size(size * 0.6f),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
