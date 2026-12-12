package com.studypur.quizx.student.quiz

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.creator.questions.ReportType
import com.studypur.quizx.ui.reports.ReportReplyThreadDialog
import com.studypur.quizx.ui.reports.ReportReplyUiItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyReportsScreen(
    onBackClick: () -> Unit,
    viewModel: MyReportsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    val state by viewModel.state.collectAsState()
    LaunchedEffect(userId) {
        if (userId.isNotBlank()) viewModel.load(userId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_my_reports_replies)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                userId.isBlank() -> Text(
                    "Sign in to track your reports.",
                    modifier = Modifier.align(Alignment.Center)
                )
                state.isLoading && state.reports.isEmpty() -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                state.error != null && state.reports.isEmpty() -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(state.error.orEmpty())
                    TextButton(onClick = { viewModel.load(userId) }) { Text(stringResource(R.string.action_retry)) }
                }
                state.reports.isEmpty() -> Text(
                    "You haven't filed any reports yet.",
                    modifier = Modifier.align(Alignment.Center)
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.reports, key = { "${it.type.name}_${it.reportId}" }) { report ->
                        MyReportCard(report = report, onOpenThread = { viewModel.observeThread(report) })
                    }
                }
            }
        }
    }

    state.threadReport?.let { report ->
        ReportReplyThreadDialog(
            reportLabel = "${reportTypeLabel(report.type)} ${report.relatedId.take(8)} · ${report.reportId.take(8)}",
            currentUserId = userId,
            replies = state.threadReplies.map { reply ->
                ReportReplyUiItem(
                    replyId = reply.replyId,
                    senderId = reply.senderId,
                    senderName = reply.senderName,
                    senderRole = reply.senderRole,
                    message = reply.message,
                    createdAtMillis = reply.createdAt?.time
                )
            },
            isLoading = state.isThreadLoading,
            isSending = state.isSendingReply,
            error = state.threadError,
            onSend = { message -> viewModel.sendReply(report, message) },
            onDismiss = viewModel::clearThread
        )
    }
}

@Composable
private fun MyReportCard(report: MyReportItem, onOpenThread: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${reportTypeLabel(report.type)} report",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = statusLabel(report.status),
                    color = statusColor(report.status),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text("Question: ${report.questionId}", style = MaterialTheme.typography.bodySmall)
            if (report.type == ReportType.COMMENT) {
                Text("Comment: ${report.relatedId}", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text("Reason: ${report.reason}", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Submitted ${formatDate(report.timestamp)} · Report ${report.reportId.take(8)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            report.statusUpdatedAtMillis?.let { updatedAt ->
                Text(
                    "Last status update: ${formatDate(updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(onClick = onOpenThread, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_view_conversation_reply))
            }
        }
    }
}

private fun reportTypeLabel(type: ReportType): String = when (type) {
    ReportType.QUESTION -> "Question"
    ReportType.COMMENT -> "Comment"
}

private fun statusLabel(status: String): String = when (status.uppercase()) {
    "RE_EVALUATING" -> "Under review"
    "RESOLVED" -> "Resolved"
    "DISMISSED" -> "Dismissed"
    else -> "Pending"
}

@Composable
private fun statusColor(status: String) = when (status.uppercase()) {
    "RESOLVED" -> MaterialTheme.colorScheme.primary
    "DISMISSED" -> MaterialTheme.colorScheme.error
    "RE_EVALUATING" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault()).format(Date(timestamp))
