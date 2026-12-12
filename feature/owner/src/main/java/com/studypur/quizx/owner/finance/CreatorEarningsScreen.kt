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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.data.finance.CreatorEarningsSummary
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CreatorEarningsScreen(
    onBack: () -> Unit,
    onCreatorClick: (String) -> Unit,
    viewModel: CreatorEarningsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    var query by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_creator_earnings_sheet)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = { viewModel.load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh creator earnings")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading && state.result == null -> LoadingState(Modifier.padding(padding))
            state.error != null && state.result == null -> ErrorState(
                title = "Couldn't load creator earnings",
                description = state.error?.message,
                onRetry = { viewModel.load() },
                modifier = Modifier.padding(padding)
            )
            state.result != null -> {
                val result = state.result!!
                val filtered = result.creators.filter {
                    query.isBlank() || it.creatorName.contains(query, ignoreCase = true) || it.creatorId.contains(query, ignoreCase = true)
                }
                LazyColumn(modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp)) {
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(stringResource(R.string.ui_search_creator_name_or_id)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        )
                        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(stringResource(R.string.ui_all_creators), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Earnings ${formatInr(result.totals.creatorEarnings)} · Available ${formatInr(result.totals.availableEarnings)}")
                                Text("Settled ${formatInr(result.totals.settledEarnings)} · Platform share ${formatInr(result.totals.platformShare)}")
                            }
                        }
                        Text("${filtered.size} creators", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "No ledger entries match this search.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                            )
                        }
                    }
                    items(filtered, key = { it.creatorId }) { creator ->
                        CreatorEarningsCard(creator = creator, onClick = { onCreatorClick(creator.creatorId) })
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CreatorEarningsCard(creator: CreatorEarningsSummary, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(creator.creatorName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(formatInr(creator.creatorEarnings), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text("ID: ${creator.creatorId}", style = MaterialTheme.typography.bodySmall)
            Text("Available ${formatInr(creator.availableEarnings)} · Settled ${formatInr(creator.settledEarnings)}")
            Text("Sales ${formatInr(creator.totalSales)} · Fees ${formatInr(creator.gatewayFees)} · ${creator.entryCount} entries")
        }
    }
}
