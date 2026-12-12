package com.studypur.quizx.creator.dashboard

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.creator.quiz.TestModel

@Composable
fun CreatorDashboard(
    onManageBatchesClick: () -> Unit,
    onMyEarningsClick: () -> Unit,
    onReviewReportsClick: () -> Unit = {},
    onReviewCommentReportsClick: () -> Unit = {},
    onAnalyticsClick: () -> Unit = {},
    onSeriesBuilderClick: () -> Unit,
    viewModel: CreatorDashboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context) ?: return

    LaunchedEffect(userId) {
        viewModel.loadData(userId)
    }

    val state by viewModel.state.collectAsState()
    var selectedQuizForStats by remember { mutableStateOf<TestModel?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(stringResource(R.string.ui_creator_dashboard), style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))

        // Revenue & Stats Panel
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.ui_revenue_analytics_summary), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                if (state.isLoading) {
                    CircularProgressIndicator()
                } else {
                    Text("Total Earnings: ₹${state.totalEarnings}")
                    Text("Pending Payouts: ₹${state.pendingPayouts}")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Total Quiz Attempts: ${state.totalQuizAttempts}")
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Pinned Quizzes Panel
        if (state.pinnedQuizzes.isNotEmpty()) {
            Text(stringResource(R.string.ui_pinned_quizzes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            state.pinnedQuizzes.forEach { quiz ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(quiz.title, style = MaterialTheme.typography.titleSmall)
                            Text("Attempts: ${quiz.attemptCount}", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { selectedQuizForStats = quiz }) {
                            Icon(Icons.Filled.Info, contentDescription = "Quick Stats", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        Divider()
        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = onManageBatchesClick) {
            Text(stringResource(R.string.ui_manage_batches_quizzes))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onSeriesBuilderClick) {
            Text(stringResource(R.string.ui_test_series_builder))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onMyEarningsClick) {
            Text(stringResource(R.string.ui_my_earnings_payouts))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onReviewReportsClick) {
            Text(stringResource(R.string.ui_review_student_reports))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onReviewCommentReportsClick) {
            Text(stringResource(R.string.ui_review_comment_reports))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(modifier = Modifier.fillMaxWidth(), onClick = onAnalyticsClick) {
            Text(stringResource(R.string.ui_analytics))
        }
    }

    // Quick Stats Popup
    selectedQuizForStats?.let { quiz ->
        AlertDialog(
            onDismissRequest = { selectedQuizForStats = null },
            title = { Text("Quick Stats: ${quiz.title}") },
            text = {
                Column {
                    Text("Total Attempts: ${quiz.attemptCount}")
                    Text("Duration: ${quiz.duration} mins")
                    Text("Total Marks: ${quiz.totalMarks}")
                    Text("Status: ${quiz.state.uppercase()}")
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedQuizForStats = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}
