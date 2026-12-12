package com.studypur.quizx.owner.payments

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import com.studypur.quizx.payment.RefundRequest

@Composable
fun RefundRequests(viewModel: RefundRequestsViewModel = hiltViewModel()) {
    val showMessage = AppMessage.show()
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    var pendingDecision by remember { mutableStateOf<Pair<String, String>?>(null) }

    pendingDecision?.let { (requestId, action) ->
        val isApproval = action == ACTION_APPROVE
        AlertDialog(
            onDismissRequest = { pendingDecision = null },
            title = { Text(if (isApproval) "Process refund?" else "Reject refund request?") },
            text = {
                Text(
                    if (isApproval) "This will issue the refund through Razorpay and revoke the related content access."
                    else "The customer will be notified that the refund request was rejected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDecision = null
                        viewModel.decide(requestId, action, showMessage)
                    }
                ) { Text(if (isApproval) "Process refund" else "Reject request") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDecision = null }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.ui_refund_requests), style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.requests.isEmpty() -> ErrorState(
                    title = "Couldn't load refund requests",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                state.requests.isEmpty() -> EmptyState(
                    title = "No pending refund requests",
                    description = "You're caught up."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.requests, key = { it.refundRequestId }) { request ->
                        RefundRequestCard(
                            request = request,
                            isWorking = state.workingOn == request.refundRequestId,
                            onDecision = { action -> pendingDecision = request.refundRequestId to action }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RefundRequestCard(
    request: RefundRequest,
    isWorking: Boolean,
    onDecision: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Customer: ${request.userId}", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Payment: ${request.paymentId}", style = MaterialTheme.typography.bodySmall)
            Text("Item: ${request.itemId}", style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Amount: ₹${"%.2f".format(request.amount)}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(stringResource(R.string.refund_dialog_reason_label), style = MaterialTheme.typography.labelLarge)
            Text(request.reason, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    enabled = !isWorking,
                    onClick = { onDecision(ACTION_REJECT) }
                ) { Text(stringResource(R.string.ui_reject), color = MaterialTheme.colorScheme.error) }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = !isWorking,
                    onClick = { onDecision(ACTION_APPROVE) }
                ) { Text(if (isWorking) "Working..." else "Approve refund") }
            }
        }
    }
}

private const val ACTION_APPROVE = "APPROVE"
private const val ACTION_REJECT = "REJECT"
