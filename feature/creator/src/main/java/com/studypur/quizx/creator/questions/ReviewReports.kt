package com.studypur.quizx.creator.questions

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.reports.ReportReplyThreadDialog
import com.studypur.quizx.ui.reports.ReportReplyUiItem
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewReports(viewModel: ReviewReportsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val currentUserId = GetSession.getUserId(context).orEmpty()
    val isOwner = GetSession.getUserRole(context).name == "OWNER"
    LaunchedEffect(currentUserId, isOwner) {
        if (currentUserId.isNotBlank()) viewModel.load(currentUserId, isOwner)
    }
    val state by viewModel.state.collectAsState()
    var threadReport by remember { mutableStateOf<ReportedQuestion?>(null) }

    LaunchedEffect(threadReport?.reportId) {
        threadReport?.reportId?.let(viewModel::observeThread)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_reported_questions), fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.reports.isEmpty() -> ErrorState(
                    title = "Couldn't load reports",
                    description = state.error?.message,
                    onRetry = { viewModel.load(currentUserId, isOwner) }
                )
                state.reports.isEmpty() -> EmptyState(
                    title = "All clear",
                    description = "No pending reports right now."
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(state.reports, key = { it.reportId }) { report ->
                        ReportCard(
                            report = report,
                            question = state.questionsById[report.questionId],
                            onReply = { threadReport = report },
                            onStatusChange = { newStatus -> viewModel.setStatus(report.reportId, newStatus) },
                            onReevaluate = { viewModel.requestReevaluation(report.reportId) }
                        )
                    }
                    if (!state.endReached) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.height(20.dp))
                                } else {
                                    OutlinedButton(onClick = { viewModel.loadMore() }) {
                                        Text(stringResource(com.studypur.quizx.core.ui.R.string.pagination_load_older_reports))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    threadReport?.let { report ->
        ReportReplyThreadDialog(
            reportLabel = "Question ${report.questionId.take(8)} · ${report.reportId.take(8)}",
            currentUserId = currentUserId,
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
            onSend = { message -> viewModel.sendReply(report.reportId, message) },
            onDismiss = {
                threadReport = null
                viewModel.clearThread()
            }
        )
    }
}

@Composable
private fun ReportCard(
    report: ReportedQuestion,
    question: Question?,
    onReply: () -> Unit,
    onStatusChange: (String) -> Unit,
    onReevaluate: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Report ID: ${report.reportId.take(8)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text("Question ID: ${report.questionId}", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Question: ${question?.questionText?.ifBlank { "Question text unavailable" } ?: "Question text unavailable"}",
                style = MaterialTheme.typography.bodyMedium
            )
            question?.let { item ->
                listOf("A" to item.optionA, "B" to item.optionB, "C" to item.optionC, "D" to item.optionD)
                    .filter { it.second.isNotBlank() }
                    .forEach { (label, option) ->
                        Text("$label. $option", style = MaterialTheme.typography.bodySmall)
                    }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Reason: ${report.reason}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(onClick = onReply, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_open_creator_student_conversation))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Button(
                    onClick = onReevaluate,
                    enabled = report.status == "PENDING",
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                ) { Text(if (report.status == "RE_EVALUATING") "Under review" else "Re-evaluate") }
                Button(
                    onClick = { onStatusChange("RESOLVED") },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text(stringResource(R.string.ui_mark_resolved)) }
                OutlinedButton(onClick = { onStatusChange("DISMISSED") }) { Text(stringResource(R.string.ui_dismiss)) }
            }
        }
    }
}
