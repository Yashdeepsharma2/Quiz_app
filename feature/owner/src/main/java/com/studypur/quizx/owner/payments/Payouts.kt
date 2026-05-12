package com.studypur.quizx.owner.payments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun Payouts(viewModel: PayoutsViewModel = hiltViewModel()) {
    val showMessage = AppMessage.show()
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Payout Requests", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.requests.isEmpty() -> ErrorState(
                    title = "Couldn't load payout requests",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                state.requests.isEmpty() -> EmptyState(
                    title = "No pending requests",
                    description = "You're caught up."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.requests, key = { it.requestId }) { request ->
                        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    "Creator ID: ${request.creatorId}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Amount: ₹${"%.2f".format(request.amount)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Status: ${request.status}",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                if (request.status == "PENDING") {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(
                                            enabled = state.workingOn != request.requestId,
                                            onClick = {
                                                viewModel.decide(request.requestId, "REJECTED") {
                                                    showMessage(it)
                                                }
                                            }
                                        ) {
                                            Text("Reject", color = MaterialTheme.colorScheme.error)
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            enabled = state.workingOn != request.requestId,
                                            onClick = {
                                                viewModel.decide(request.requestId, "APPROVED") {
                                                    showMessage(it)
                                                }
                                            }
                                        ) {
                                            Text(
                                                if (state.workingOn == request.requestId) "Working..."
                                                else "Approve"
                                            )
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
}
