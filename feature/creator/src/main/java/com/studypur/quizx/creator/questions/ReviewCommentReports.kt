package com.studypur.quizx.creator.questions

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.reports.ReportReplyThreadDialog
import com.studypur.quizx.ui.reports.ReportReplyUiItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewCommentReports(
    onNavigateBack: () -> Unit,
    viewModel: ReviewCommentReportsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val reviewerId = GetSession.getUserId(context).orEmpty()
    val isOwner = GetSession.getUserRole(context).name == "OWNER"
    var threadReport by remember { mutableStateOf<ReportedComment?>(null) }

    LaunchedEffect(reviewerId, isOwner) {
        if (reviewerId.isNotBlank()) viewModel.loadReports(reviewerId, isOwner)
    }
    LaunchedEffect(threadReport?.reportId) {
        threadReport?.reportId?.let(viewModel::observeThread)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_comment_reports)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when {
                state.isLoading && state.reports.isEmpty() -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                state.error != null && state.reports.isEmpty() -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Couldn't load reports: ${state.error}")
                    TextButton(onClick = { viewModel.loadReports(reviewerId, isOwner) }) { Text(stringResource(R.string.action_retry)) }
                }
                state.reports.isEmpty() -> Text(
                    text = "No pending comment reports.",
                    modifier = Modifier.align(Alignment.Center)
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(state.reports, key = { it.reportId }) { report ->
                        ReportedCommentItem(
                            report = report,
                            commentText = state.commentTextById[report.commentId],
                            onReply = { threadReport = report },
                            onDismiss = { viewModel.updateReportStatus(report.reportId, "DISMISSED") },
                            onResolve = { viewModel.updateReportStatus(report.reportId, "RESOLVED") }
                        )
                    }
                }
            }
        }
    }

    threadReport?.let { report ->
        ReportReplyThreadDialog(
            reportLabel = "Comment ${report.commentId.take(8)} · ${report.reportId.take(8)}",
            currentUserId = reviewerId,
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
fun ReportedCommentItem(
    report: ReportedComment,
    commentText: String?,
    onReply: () -> Unit,
    onDismiss: () -> Unit,
    onResolve: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "Reported by: ${report.reporterId}", style = MaterialTheme.typography.bodySmall)
            Text(text = "Question ID: ${report.questionId}", style = MaterialTheme.typography.bodySmall)
            Text(text = "Comment ID: ${report.commentId}", style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Comment: ${commentText?.takeIf { it.isNotBlank() } ?: "Comment unavailable or already removed."}", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Reason:", fontWeight = FontWeight.Bold)
            Text(text = report.reason, style = MaterialTheme.typography.bodyMedium)

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(onClick = onReply, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_open_creator_student_conversation))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.ui_dismiss)) }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onResolve) { Text(stringResource(R.string.ui_resolve_delete)) }
            }
        }
    }
}
