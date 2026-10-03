package com.studypur.quizx.owner.finance

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.ErrorState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RawCsvExportScreen(
    onBack: () -> Unit,
    viewModel: RawCsvExportViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    var selectedDays by remember { mutableIntStateOf(30) }
    var range by remember { mutableStateOf(financeDateRange(30)) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val (fromMillis, toMillis) = range
            scope.launch {
                try {
                    val csv = withContext(Dispatchers.IO) { viewModel.buildCsv(fromMillis, toMillis) }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(csv) }
                            ?: error("Couldn't open the selected file.")
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Exported ${viewModel.state.value.rowsExported} transaction rows.", Toast.LENGTH_SHORT).show()
                    }
                } catch (error: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "CSV export failed: ${error.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Raw CSV Data Export") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Export raw payment records", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("Choose a time window, then save a CSV with payment identifiers, customer and item IDs, statuses, discounts, amounts, gateway references, and timestamps.", style = MaterialTheme.typography.bodyMedium)

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FINANCE_DATE_PERIODS.forEach { period ->
                    FilterChip(
                        selected = selectedDays == period.days,
                        onClick = {
                            selectedDays = period.days
                            range = financeDateRange(period.days)
                        },
                        label = { Text(period.label) }
                    )
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Selected range", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${formatFinanceDate(range.first)} — ${formatFinanceDate(range.second)}")
                    Text("Exports are capped at 20,000 rows per file. Use a narrower date range if you need a larger data set.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.error != null) {
                ErrorState(
                    title = "Previous export failed",
                    description = state.error?.message,
                    modifier = Modifier.height(160.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    val suffix = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                    saveLauncher.launch("quizx-raw-transactions-$suffix.csv")
                },
                enabled = !state.isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isExporting) {
                    CircularProgressIndicator()
                    Text("  Fetching ${state.rowsExported} rows…")
                } else {
                    Icon(Icons.Default.FileDownload, contentDescription = null)
                    Text("  Save raw transactions CSV")
                }
            }
        }
    }
}
