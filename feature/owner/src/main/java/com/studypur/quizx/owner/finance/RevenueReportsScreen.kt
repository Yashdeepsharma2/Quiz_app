package com.studypur.quizx.owner.finance

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.data.finance.RevenueDay
import com.studypur.quizx.data.finance.RevenueReport
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevenueReportsScreen(
    onBack: () -> Unit,
    viewModel: RevenueReportsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    var selectedDays by remember { mutableIntStateOf(30) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val report = state.report
        if (uri != null && report != null) {
            val csv = revenueReportCsv(report)
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(csv) }
                        ?: error("Couldn't open the selected file.")
                    withContext(Dispatchers.Main) { Toast.makeText(context, "Revenue report saved.", Toast.LENGTH_SHORT).show() }
                } catch (error: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Export failed: ${error.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_revenue_reports_export)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = {
                        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                        exportLauncher.launch("quizx-revenue-report-$date.csv")
                    }, enabled = state.report != null) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Export revenue report CSV")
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
                FINANCE_DATE_PERIODS.forEach { period ->
                    FilterChip(
                        selected = selectedDays == period.days,
                        onClick = {
                            selectedDays = period.days
                            viewModel.loadPeriod(period.days)
                        },
                        label = { Text(period.label) }
                    )
                }
            }
            when {
                state.isLoading && state.report == null -> LoadingState()
                state.error != null && state.report == null -> ErrorState(
                    title = "Couldn't load revenue report",
                    description = state.error?.message,
                    onRetry = { viewModel.loadPeriod(selectedDays) }
                )
                state.report != null -> RevenueReportContent(state.report!!)
            }
        }
    }
}

@Composable
private fun RevenueReportContent(report: RevenueReport) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Card(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stringResource(R.string.ui_revenue_summary), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${formatFinanceDate(report.fromMillis)} — ${formatFinanceDate(report.toMillis)}", style = MaterialTheme.typography.bodySmall)
                    Text("Gross captured: ${formatInr(report.grossRevenue)}")
                    Text("Refunds: ${formatInr(report.refundAmount)} · Net revenue: ${formatInr(report.netRevenue)}")
                    Text("Successful: ${report.successfulPayments} · Refunded: ${report.refundedPayments}")
                    Text("Creator earnings: ${formatInr(report.creatorEarnings)} · Platform share: ${formatInr(report.platformShare)}")
                    Text("Gateway fees and GST: ${formatInr(report.gatewayFees)}")
                }
            }
            Text(stringResource(R.string.ui_daily_revenue_breakdown), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
        }
        if (report.daily.isEmpty()) {
            item { Text(stringResource(R.string.ui_no_revenue_activity_in_this_period), modifier = Modifier.padding(vertical = 16.dp)) }
        }
        items(report.daily, key = { it.date }) { day -> RevenueDayRow(day) }
    }
}

@Composable
private fun RevenueDayRow(day: RevenueDay) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatFinanceDay(day.date), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(formatInr(day.netRevenue), fontWeight = FontWeight.SemiBold)
            }
            Text("Gross ${formatInr(day.grossRevenue)} · Refunds ${formatInr(day.refundAmount)}", style = MaterialTheme.typography.bodySmall)
            Text("Creator ${formatInr(day.creatorEarnings)} · Platform ${formatInr(day.platformShare)} · Fees ${formatInr(day.gatewayFees)}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun revenueReportCsv(report: RevenueReport): String = buildString {
    appendLine(listOf("Section", "Date", "Gross revenue INR", "Refunds INR", "Net revenue INR", "Creator earnings INR", "Platform share INR", "Gateway fees INR", "Successful payments", "Refunded payments").joinToString(",") { csvCell(it) })
    appendLine(listOf("SUMMARY", "${report.fromMillis}..${report.toMillis}", report.grossRevenue, report.refundAmount, report.netRevenue, report.creatorEarnings, report.platformShare, report.gatewayFees, report.successfulPayments, report.refundedPayments).joinToString(",") { csvCell(it) })
    report.daily.forEach { day ->
        appendLine(listOf("DAILY", day.date, day.grossRevenue, day.refundAmount, day.netRevenue, day.creatorEarnings, day.platformShare, day.gatewayFees, day.successfulPayments, day.refundedPayments).joinToString(",") { csvCell(it) })
    }
}
