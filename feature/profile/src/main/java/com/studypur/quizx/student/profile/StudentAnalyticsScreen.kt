package com.studypur.quizx.student.profile

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.data.results.ResultRepository
import com.studypur.quizx.result.ResultModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class StudentAnalyticsViewModel @Inject constructor(
    private val repo: ResultRepository
) : ViewModel() {

    private val _state = MutableStateFlow(StudentAnalyticsUiState())
    val state: StateFlow<StudentAnalyticsUiState> = _state.asStateFlow()

    fun load(userId: String) {
        if (userId.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // Fetch up to 200 recent results for aggregation to avoid
                // downloading huge histories on the client.
                val results = repo.getResultsForUser(userId, limit = 200)

                var totalAttempts = 0
                var totalScore = 0.0
                var totalMarks = 0.0
                var totalCorrect = 0
                var totalAttempted = 0

                val topicCorrect = mutableMapOf<String, Int>()
                val topicTotal = mutableMapOf<String, Int>()

                for (r in results) {
                    totalAttempts++
                    totalScore += r.score
                    totalMarks += r.totalMarks
                    totalCorrect += r.correctCount
                    totalAttempted += (r.correctCount + r.wrongCount)

                    // The backend gives us pre-computed topic performance per attempt,
                    // but for overall stats, we should ideally aggregate raw counts.
                    // Since we only have the percentage map in the result model, we
                    // can simply average the percentages. In a real scenario, we'd
                    // use raw counts.
                    r.topicPerformance.forEach { (topic, pct) ->
                        // Weighting each test equally for simplicity
                        val currentSum = topicCorrect[topic] ?: 0
                        topicCorrect[topic] = currentSum + pct.toInt()

                        val currentCount = topicTotal[topic] ?: 0
                        topicTotal[topic] = currentCount + 1
                    }
                }

                val avgScorePct = if (totalMarks > 0) (totalScore / totalMarks) * 100 else 0.0
                val avgAccuracy = if (totalAttempted > 0) (totalCorrect.toDouble() / totalAttempted) * 100 else 0.0

                val avgTopicPerformance = topicCorrect.mapValues { (topic, sum) ->
                    val count = topicTotal[topic] ?: 1
                    sum.toDouble() / count
                }.toList().sortedByDescending { it.second }.toMap()

                _state.update {
                    it.copy(
                        isLoading = false,
                        totalAttempts = totalAttempts,
                        averageScorePercentage = avgScorePct,
                        averageAccuracy = avgAccuracy,
                        totalQuestionsAttempted = totalAttempted,
                        totalCorrectAnswers = totalCorrect,
                        topicPerformance = avgTopicPerformance
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}

data class StudentAnalyticsUiState(
    val isLoading: Boolean = true,
    val totalAttempts: Int = 0,
    val averageScorePercentage: Double = 0.0,
    val averageAccuracy: Double = 0.0,
    val totalQuestionsAttempted: Int = 0,
    val totalCorrectAnswers: Int = 0,
    val topicPerformance: Map<String, Double> = emptyMap(),
    val error: Throwable? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentAnalyticsScreen(
    onBack: () -> Unit,
    viewModel: StudentAnalyticsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()

    LaunchedEffect(userId) {
        viewModel.load(userId)
    }

    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_performance_analytics)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (state.error != null) {
                Text(
                    text = "Failed to load analytics: ${state.error?.message}",
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Overview",
                        style = MaterialTheme.typography.titleLarge
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        StatCard(
                            modifier = Modifier.weight(1f),
                            title = "Total Attempts",
                            value = state.totalAttempts.toString()
                        )
                        StatCard(
                            modifier = Modifier.weight(1f),
                            title = "Avg Score",
                            value = "${String.format("%.1f", state.averageScorePercentage)}%"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        StatCard(
                            modifier = Modifier.weight(1f),
                            title = "Accuracy",
                            value = "${String.format("%.1f", state.averageAccuracy)}%"
                        )
                        StatCard(
                            modifier = Modifier.weight(1f),
                            title = "Qs Attempted",
                            value = state.totalQuestionsAttempted.toString()
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = "Topic Performance",
                        style = MaterialTheme.typography.titleLarge
                    )

                    if (state.topicPerformance.isEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Text(
                                text = "Not enough data yet. Attempt quizzes with topic tags to see performance.",
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                state.topicPerformance.forEach { (topic, pct) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(text = topic, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        Text(
                                            text = "${String.format("%.1f", pct)}%",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = (pct / 100).toFloat().coerceIn(0f, 1f),
                                        modifier = Modifier.fillMaxWidth().height(8.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatCard(modifier: Modifier = Modifier, title: String, value: String) {
    Card(
        modifier = modifier.height(100.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = title, style = MaterialTheme.typography.labelMedium)
        }
    }
}
