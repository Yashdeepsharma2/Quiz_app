package com.studypur.quizx.owner.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.data.reports.PendingCounts
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Owner-side hub of pending operational queues. Pulls a count of items
 * waiting for action across the platform and surfaces direct shortcuts to
 * the screens that handle them.
 *
 * Counts come from `count()` aggregation queries (Firestore SDK 24.7+),
 * which is much cheaper than fetching every doc just to count.
 */
@Composable
fun Reports(
    onReviewReportsClick: () -> Unit,
    onReviewCommentReportsClick: () -> Unit,
    onCreatorRequestsClick: () -> Unit,
    onPayoutsClick: () -> Unit,
    onRefundsClick: () -> Unit,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            "Reports",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(16.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.counts == null -> ErrorState(
                    title = "Couldn't load report",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                else -> {
                    val counts = state.counts
                    if (counts != null) {
                        Column {
                            ReportRows(
                                counts = counts,
                                onReviewReportsClick = onReviewReportsClick,
                                onReviewCommentReportsClick = onReviewCommentReportsClick,
                                onCreatorRequestsClick = onCreatorRequestsClick,
                                onPayoutsClick = onPayoutsClick,
                                onRefundsClick = onRefundsClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportRows(
    counts: PendingCounts,
    onReviewReportsClick: () -> Unit,
    onReviewCommentReportsClick: () -> Unit,
    onCreatorRequestsClick: () -> Unit,
    onPayoutsClick: () -> Unit,
    onRefundsClick: () -> Unit
) {
    ReportRow(
        title = "Reported questions",
        description = "Student-reported questions awaiting creator/owner review.",
        count = counts.pendingReports,
        onAction = onReviewReportsClick,
        actionLabel = "Open queue"
    )
    ReportRow(
        title = "Reported comments",
        description = "Comments awaiting creator/owner moderation.",
        count = counts.pendingCommentReports,
        onAction = onReviewCommentReportsClick,
        actionLabel = "Open queue"
    )
    ReportRow(
        title = "Pending payouts",
        description = "Creators waiting for payout approval.",
        count = counts.pendingPayouts,
        onAction = onPayoutsClick,
        actionLabel = "Review payouts"
    )
    ReportRow(
        title = "Creator approval requests",
        description = "Students who requested CREATOR access.",
        count = counts.pendingCreatorRequests,
        onAction = onCreatorRequestsClick,
        actionLabel = "Review requests"
    )
    ReportRow(
        title = "Pending refunds",
        description = "Refund requests waiting on owner action.",
        count = counts.pendingRefunds,
        onAction = onRefundsClick,
        actionLabel = "Review refunds"
    )
}

@Composable
private fun ReportRow(
    title: String,
    description: String,
    count: Long,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = if (count > 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (count > 0) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}
