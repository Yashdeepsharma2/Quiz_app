package com.studypur.quizx.owner.finance

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.data.finance.FinanceTransaction
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

private val TRANSACTION_FILTERS = listOf("ALL", "SUCCESS", "PENDING", "FAILED", "REFUNDED")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceTransactionsScreen(
    onBack: () -> Unit,
    viewModel: FinanceTransactionsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_all_transactions)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { viewModel.load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh transactions")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TRANSACTION_FILTERS.forEach { status ->
                    FilterChip(
                        selected = state.status == status,
                        onClick = { viewModel.setStatus(status) },
                        label = { Text(status.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            when {
                state.isLoading && state.rows.isEmpty() -> LoadingState()
                state.error != null && state.rows.isEmpty() -> ErrorState(
                    title = "Couldn't load transactions",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                state.rows.isEmpty() -> EmptyState(
                    title = "No transactions found",
                    description = "Try a different status filter."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    item {
                        Text(
                            "${state.rows.size}${if (state.hasMore) "+" else ""} transaction rows",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    items(state.rows, key = { it.documentId }) { transaction ->
                        FinanceTransactionRow(transaction)
                    }
                    if (state.error != null) {
                        item {
                            Text(state.error?.message ?: "Couldn't load more transactions", color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { viewModel.loadMore() }) { Text(stringResource(R.string.action_retry)) }
                        }
                    }
                    if (state.hasMore || state.isLoadingMore) {
                        item {
                            TextButton(
                                onClick = { viewModel.loadMore() },
                                enabled = !state.isLoadingMore,
                                modifier = Modifier.fillMaxWidth().padding(8.dp)
                            ) {
                                if (state.isLoadingMore) CircularProgressIndicator()
                                else Text(stringResource(R.string.ui_load_more))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceTransactionRow(transaction: FinanceTransaction) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(transaction.status, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(formatInr(transaction.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text("${transaction.itemId.ifBlank { "Unknown item" }} · ${formatFinanceDate(transaction.createdAtMillis)}", style = MaterialTheme.typography.bodyMedium)
            Text("Payment: ${transaction.paymentId}", style = MaterialTheme.typography.bodySmall)
            Text("Customer: ${transaction.userId.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
            Text("Razorpay: ${transaction.razorpayPaymentId.ifBlank { transaction.razorpayOrderId.ifBlank { "—" } }}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
