package com.studypur.quizx.creator.analytics

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@HiltViewModel
class CreatorAnalyticsViewModel @Inject constructor(
    private val functions: FirebaseFunctions
) : ViewModel() {

    data class UiState(
        val isLoading: Boolean = true,
        val data: CreatorAnalytics? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val result = functions.getHttpsCallable("getCreatorAnalytics")
                    .call(emptyMap<String, Any?>())
                    .await()
                @Suppress("UNCHECKED_CAST")
                val raw = result.data as? Map<String, Any?> ?: emptyMap()
                @Suppress("UNCHECKED_CAST")
                val topRaw = raw["topTests"] as? List<Map<String, Any?>> ?: emptyList()
                val topTests = topRaw.map { row ->
                    TopTest(
                        testId = row["testId"] as? String ?: "",
                        title = row["title"] as? String ?: "",
                        attemptCount = (row["attemptCount"] as? Number)?.toInt() ?: 0,
                        isPaid = (row["isPaid"] as? Boolean) == true,
                        price = (row["price"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                @Suppress("UNCHECKED_CAST")
                val byDayRaw = raw["revenueByDay"] as? Map<String, Any?> ?: emptyMap()
                val revenueByDay = byDayRaw.mapValues { (_, v) -> (v as? Number)?.toDouble() ?: 0.0 }

                val data = CreatorAnalytics(
                    totalBatches = (raw["totalBatches"] as? Number)?.toInt() ?: 0,
                    totalTests = (raw["totalTests"] as? Number)?.toInt() ?: 0,
                    totalAttempts = (raw["totalAttempts"] as? Number)?.toInt() ?: 0,
                    totalRevenue = (raw["totalRevenue"] as? Number)?.toDouble() ?: 0.0,
                    last30dRevenue = (raw["last30dRevenue"] as? Number)?.toDouble() ?: 0.0,
                    totalFollowers = (raw["totalFollowers"] as? Number)?.toInt() ?: 0,
                    topTests = topTests,
                    revenueByDay = revenueByDay
                )
                _state.update { it.copy(isLoading = false, data = data) }
            } catch (e: Exception) {
                Logger.e("CreatorAnalyticsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e.message ?: "Failed to load analytics") }
            }
        }
    }
}

@Composable
fun CreatorAnalyticsScreen(
    viewModel: CreatorAnalyticsViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()

    when {
        state.isLoading -> LoadingState()
        state.error != null -> ErrorState(
            title = "Couldn't load analytics",
            description = state.error,
            onRetry = viewModel::load
        )
        else -> {
            // Capture once so smart-casting works inside the branch
            // (`state.data` is a property access on a flow-derived
            // value, smart-cast can't reach across it).
            val data = state.data
            if (data != null) AnalyticsContent(data)
        }
    }
}

@Composable
private fun AnalyticsContent(a: CreatorAnalytics) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Overview",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(label = "Batches", value = a.totalBatches.toString(), modifier = Modifier.weight(1f))
                StatCard(label = "Tests", value = a.totalTests.toString(), modifier = Modifier.weight(1f))
                StatCard(label = "Attempts", value = a.totalAttempts.toString(), modifier = Modifier.weight(1f))
                StatCard(label = "Followers", value = a.totalFollowers.toString(), modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    label = "Total revenue",
                    value = "₹${a.totalRevenue.toInt()}",
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Last 30 days",
                    value = "₹${a.last30dRevenue.toInt()}",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Top tests by attempts",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
        if (a.topTests.isEmpty()) {
            item {
                Text(
                    text = "No attempts yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(a.topTests) { test ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(test.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (test.isPaid) "₹${test.price.toInt()}" else "Free",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${test.attemptCount}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Revenue, last 14 days",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
        item {
            // Sparse text-only daily breakdown — no chart dependency. The
            // revenueByDay map skips zero-revenue days; we show those that
            // had revenue in reverse chronological order.
            val rows = a.revenueByDay.entries.sortedByDescending { it.key }
            if (rows.isEmpty()) {
                Text(
                    text = "No revenue in the last 14 days.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column {
                    rows.forEach { (day, amount) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(day, style = MaterialTheme.typography.bodyMedium)
                            Text("₹${amount.toInt()}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
