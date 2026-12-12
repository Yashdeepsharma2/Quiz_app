package com.studypur.quizx.student.battle

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.ErrorState

/**
 * Matchmaking entry screen: tap "Find opponent", we poll [joinBattleQueue]
 * until the server pairs us with someone, then [onMatched] navigates to the
 * arena. Cancel returns to the previous screen.
 */
@Composable
fun BattleMatchmakingScreen(
    testId: String,
    onMatched: (battleId: String) -> Unit,
    onClose: () -> Unit,
    viewModel: BattleMatchmakingViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val displayName = GetSession.getUserId(context).orEmpty().take(8)

    LaunchedEffect(state.matchedBattleId) {
        state.matchedBattleId?.let { onMatched(it) }
    }

    if (state.error != null) {
        ErrorState(
            title = "Couldn't find a match",
            description = state.error,
            onRetry = { viewModel.startSearch(testId, displayName) }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Quiz Battle",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "1v1 head-to-head. Same questions, fastest accurate player wins.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(48.dp))

        if (state.isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Searching for an opponent...",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = {
                    viewModel.cancel()
                    onClose()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.quiz_cancel))
            }
        } else {
            Button(
                onClick = { viewModel.startSearch(testId, displayName) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_find_opponent))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_back))
            }
        }
    }
}
