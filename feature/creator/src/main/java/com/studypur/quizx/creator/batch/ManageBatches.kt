package com.studypur.quizx.creator.batch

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun ManageBatches(
    onCreateBatchClick: () -> Unit,
    onAddSubjectClick: (String) -> Unit = {},
    onCreateQuizClick: (String) -> Unit = {},
    onEditBatchClick: (String) -> Unit = {},
    viewModel: ManageBatchesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = onCreateBatchClick,
            modifier = Modifier.padding(16.dp).fillMaxWidth()
        ) {
            Text("Create New Batch")
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.batches.isEmpty() -> ErrorState(
                    title = "Couldn't load batches",
                    description = state.error?.message,
                    onRetry = { viewModel.load(userId) }
                )
                state.batches.isEmpty() -> EmptyState(
                    title = "No batches yet",
                    description = "Tap Create New Batch above to publish your first one.",
                    actionLabel = "Create Batch",
                    onAction = onCreateBatchClick
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.batches, key = { it.batchId }) { batch ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(text = batch.title, style = MaterialTheme.typography.titleMedium)
                                Text(text = "Exam: ${batch.examName}")
                                Text(text = "Price: ${batch.price}")
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    TextButton(onClick = { onAddSubjectClick(batch.batchId) }) {
                                        Text("Subjects")
                                    }
                                    TextButton(onClick = { onCreateQuizClick(batch.batchId) }) {
                                        Text("Quiz")
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { onEditBatchClick(batch.batchId) }) {
                                        Text("Edit")
                                    }
                                    TextButton(onClick = { viewModel.delete(batch.batchId) }) {
                                        Text("Delete")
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
