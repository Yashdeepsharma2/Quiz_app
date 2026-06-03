package com.studypur.quizx.creator.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun CreatorDashboard(
    onManageBatchesClick: () -> Unit,
    onMyEarningsClick: () -> Unit,
    onReviewReportsClick: () -> Unit = {},
    onReviewCommentReportsClick: () -> Unit = {},
    onAnalyticsClick: () -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Creator Dashboard", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onManageBatchesClick) {
            Text("Manage Batches & Quizzes")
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
        Button(onClick = onAnalyticsClick) {
            Text("Analytics")
        }
    }
}
