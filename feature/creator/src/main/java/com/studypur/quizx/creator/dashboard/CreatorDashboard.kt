package com.studypur.quizx.creator.dashboard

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
        Text("Creator Dashboard", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))

        // Revenue & Stats Panel
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Revenue & Analytics Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
            Text("Pinned Quizzes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
            Text("Manage Batches & Quizzes")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onSeriesBuilderClick) {
            Text("Test Series Builder")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onMyEarningsClick) {
            Text("My Earnings & Payouts")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onReviewReportsClick) {
            Text("Review Student Reports")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onReviewCommentReportsClick) {
            Text("Review Comment Reports")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(modifier = Modifier.fillMaxWidth(), onClick = onAnalyticsClick) {
            Text("Analytics")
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
                    Text("Close")
                }
            }
        )
    }
}
