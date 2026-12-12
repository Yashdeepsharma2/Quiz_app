package com.studypur.quizx.owner.finance

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.data.finance.EarningsLedgerRow
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorEarningsSheetScreen(
    creatorId: String,
    onBack: () -> Unit,
    viewModel: CreatorEarningsSheetViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(creatorId) { viewModel.load(creatorId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.summary?.summary?.creatorName ?: "Creator Earnings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        when {
            state.isLoading && state.summary == null -> LoadingState(Modifier.padding(padding))
            state.error != null && state.summary == null -> ErrorState(
                title = "Couldn't load earnings sheet",
                description = state.error?.message,
                onRetry = { viewModel.load(creatorId) },
                modifier = Modifier.padding(padding)
            )
            state.summary != null -> {
                val summary = state.summary!!.summary
                LazyColumn(modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp)) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(summary.creatorName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                Text("Creator ID: ${summary.creatorId}", style = MaterialTheme.typography.bodySmall)
                                Text("Lifetime sales ${formatInr(summary.totalSales)} · after fees ${formatInr(summary.netAfterFees)}")
                                Text("Creator share ${formatInr(summary.creatorEarnings)}")
                                Text("Available ${formatInr(summary.availableEarnings)} · settled ${formatInr(summary.settledEarnings)}")
                                Text("Refunded creator share ${formatInr(summary.refundedCreatorShare)} · platform share ${formatInr(summary.platformShare)}")
                            }
                        }
                        Text(stringResource(R.string.ui_ledger_entries), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
                    }
                    if (state.rows.isEmpty()) {
                        item {
                            Text(
                                "This creator has no earnings records.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                            )
                        }
                    }
                    items(state.rows, key = { it.entryId }) { entry -> EarningsLedgerCard(entry) }
                    if (state.error != null) {
                        item {
                            Text(state.error?.message ?: "Couldn't load more entries", color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { viewModel.loadMore() }) { Text(stringResource(R.string.action_retry)) }
                        }
                    }
                    if (state.hasMore || state.isLoadingMore) {
                        item {
                            TextButton(onClick = { viewModel.loadMore() }, enabled = !state.isLoadingMore, modifier = Modifier.fillMaxWidth()) {
                                if (state.isLoadingMore) CircularProgressIndicator() else Text(stringResource(R.string.ui_load_more_entries))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EarningsLedgerCard(entry: EarningsLedgerRow) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(entry.status, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text(formatInr(entry.creatorShare), fontWeight = FontWeight.SemiBold)
            }
            Text("${entry.itemId.ifBlank { "Item" }} · ${formatFinanceDate(entry.createdAtMillis)}", style = MaterialTheme.typography.bodyMedium)
            Text("Sale ${formatInr(entry.totalAmount)} · Fees ${formatInr(entry.razorpayFee + entry.gstOnFee)} · Net ${formatInr(entry.netAmount)}", style = MaterialTheme.typography.bodySmall)
            Text("Payment ${entry.paymentId} · Platform share ${formatInr(entry.ownerShare)}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
