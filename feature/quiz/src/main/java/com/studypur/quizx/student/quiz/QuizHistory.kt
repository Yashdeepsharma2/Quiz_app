package com.studypur.quizx.student.quiz

import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Reference migration: this is what every screen in the app should look
 * like once the Repository pattern is fully rolled out. See
 * `docs/REPOSITORY_MIGRATION_GUIDE.md` for the playbook.
 *
 * - No direct `FirebaseFirestore.getInstance()` call.
 * - All data access via [QuizHistoryViewModel] -> [ResultRepository].
 * - VM exposes a single [QuizHistoryUiState] StateFlow; the screen reacts
 *   to it with `when {}` rather than juggling 3+ separate `var x by remember`.
 * - Errors flow through the same state object so we can use the shared
 *   `ErrorState` composable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizHistory(
    onBackClick: () -> Unit,
    onResultClick: (String) -> Unit,
    viewModel: QuizHistoryViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_my_quiz_history)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading -> LoadingState()
                state.error != null -> ErrorState(
                    isOffline = !NetworkUtils.isNetworkAvailable(context),
                    description = "We couldn't load your history.",
                    onRetry = { viewModel.load(userId) }
                )
                state.results.isEmpty() -> EmptyState(
                    title = "No quizzes yet",
                    description = "Attempt a quiz and your results will show up here."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.results) { result ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .clickable { onResultClick(result.attemptId) }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Score: ${result.score} / ${result.totalMarks}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text = "Accuracy: ${String.format("%.2f", result.accuracy)}%")
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tap to view rank & details",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                    if (!state.endReached) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.isLoadingMore) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.height(20.dp)
                                    )
                                } else {
                                    OutlinedButton(onClick = { viewModel.loadMore() }) {
                                        Text(stringResource(com.studypur.quizx.core.ui.R.string.pagination_load_older_results))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
