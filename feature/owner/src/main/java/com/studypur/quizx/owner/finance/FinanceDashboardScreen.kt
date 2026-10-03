package com.studypur.quizx.owner.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.data.finance.FinanceDashboard
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceDashboardScreen(
    onBack: () -> Unit,
    onTransactions: () -> Unit,
    onCreatorEarnings: () -> Unit,
    onRevenueReports: () -> Unit,
    onRawCsv: () -> Unit,
    viewModel: FinanceDashboardViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Finance Management") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh finance data")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading && state.dashboard == null -> LoadingState(modifier = Modifier.padding(padding))
            state.error != null && state.dashboard == null -> ErrorState(
                title = "Finance data unavailable",
                description = state.error?.message,
                onRetry = { viewModel.load() },
                modifier = Modifier.padding(padding)
            )
            state.dashboard != null -> FinanceDashboardContent(
                dashboard = state.dashboard!!,
                modifier = Modifier.padding(padding),
                onTransactions = onTransactions,
                onCreatorEarnings = onCreatorEarnings,
                onRevenueReports = onRevenueReports,
                onRawCsv = onRawCsv
            )
        }
    }
}

@Composable
private fun FinanceDashboardContent(
    dashboard: FinanceDashboard,
    modifier: Modifier = Modifier,
    onTransactions: () -> Unit,
    onCreatorEarnings: () -> Unit,
    onRevenueReports: () -> Unit,
    onRawCsv: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Transaction monitoring", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("All-time activity and the last 30 days, refreshed from server-side finance records.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FinanceMetricCard("Gross captured", formatInr(dashboard.allTime.grossRevenue), Modifier.weight(1f))
            FinanceMetricCard("Net after refunds", formatInr(dashboard.allTime.netRevenue), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FinanceMetricCard("Transactions", dashboard.allTime.transactionCount.toString(), Modifier.weight(1f))
            FinanceMetricCard("Refunded", "${dashboard.allTime.refundedCount} · ${formatInr(dashboard.allTime.refundAmount)}", Modifier.weight(1f))
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Last 30 days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${dashboard.last30Days.successfulCount} successful · ${dashboard.last30Days.pendingCount} pending · ${dashboard.last30Days.failedCount} failed")
                Text("Gross ${formatInr(dashboard.last30Days.grossRevenue)} · Refunds ${formatInr(dashboard.last30Days.refundAmount)} · Net ${formatInr(dashboard.last30Days.netRevenue)}")
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Creator and platform settlement", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Creator earnings: ${formatInr(dashboard.creatorEarnings)}")
                Text("Awaiting payout: ${formatInr(dashboard.availableCreatorEarnings)} · Settled: ${formatInr(dashboard.settledCreatorEarnings)}")
                Text("Platform share: ${formatInr(dashboard.platformShare)} · Gateway fees: ${formatInr(dashboard.gatewayFees)}")
            }
        }

        Text("Finance tools", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Button(onClick = onTransactions, modifier = Modifier.fillMaxWidth()) { Text("View all transactions") }
        OutlinedButton(onClick = onCreatorEarnings, modifier = Modifier.fillMaxWidth()) { Text("Creator earnings sheet") }
        OutlinedButton(onClick = onRevenueReports, modifier = Modifier.fillMaxWidth()) { Text("Revenue reports & export") }
        OutlinedButton(onClick = onRawCsv, modifier = Modifier.fillMaxWidth()) { Text("Raw CSV data export") }

        Text("Recent transactions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (dashboard.recentTransactions.isEmpty()) {
            Text("No transactions recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            dashboard.recentTransactions.take(8).forEach { payment ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(payment.itemId.ifBlank { payment.paymentId }, style = MaterialTheme.typography.titleSmall)
                            Text("${payment.status} · ${formatFinanceDate(payment.createdAtMillis)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(formatInr(payment.amount), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceMetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
