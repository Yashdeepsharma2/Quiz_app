package com.studypur.quizx.student.quiz

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.Report
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.student.discussion.DiscussionComment

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscussionForum(
    questionId: String,
    currentUserId: String,
    currentUserName: String,
    viewModel: DiscussionViewModel = hiltViewModel()
) {
    LaunchedEffect(questionId) {
        viewModel.loadComments(questionId)
    }

    val state by viewModel.state.collectAsState()
    var inputText by remember { mutableStateOf("") }
    var replyToComment by remember { mutableStateOf<DiscussionComment?>(null) }

    var commentToReport by remember { mutableStateOf<DiscussionComment?>(null) }
    var showReportDialog by remember { mutableStateOf(false) }
    var reportReason by remember { mutableStateOf("") }

    if (showReportDialog && commentToReport != null) {
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text(stringResource(R.string.ui_report_comment)) },
            text = {
                Column {
                    Text(stringResource(R.string.ui_please_provide_a_reason_for_reporting_this_comment))
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reportReason,
                        onValueChange = { reportReason = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.ui_reason_e_g_spam_inappropriate)) }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.reportComment(
                            commentId = commentToReport!!.commentId,
                            userId = currentUserId,
                            questionId = questionId,
                            reason = reportReason
                        )
                        showReportDialog = false
                        commentToReport = null
                        reportReason = ""
                    },
                    enabled = reportReason.isNotBlank()
                ) {
                    Text(stringResource(R.string.ui_report))
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) {
                    Text(stringResource(R.string.quiz_cancel))
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Text(
            text = "Discussion",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(16.dp),
            fontWeight = FontWeight.Bold
        )

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.comments.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.ui_no_comments_yet_start_the_discussion))
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top-level comments
                val topLevelComments = state.comments.filter { it.replyToCommentId == null }
                items(topLevelComments, key = { it.commentId }) { comment ->
                    CommentItem(
                        comment = comment,
                        currentUserId = currentUserId,
                        onLike = { viewModel.toggleLike(comment.commentId, currentUserId) },
                        onDelete = { viewModel.deleteComment(comment.commentId) },
                        onReply = { replyToComment = comment },
                        onReport = {
                            commentToReport = comment
                            showReportDialog = true
                        }
                    )

                    // Replies to this comment
                    val replies = state.comments.filter { it.replyToCommentId == comment.commentId }
                    if (replies.isNotEmpty()) {
                        Column(modifier = Modifier.padding(start = 32.dp, top = 8.dp)) {
                            replies.forEach { reply ->
                                CommentItem(
                                    comment = reply,
                                    currentUserId = currentUserId,
                                    onLike = { viewModel.toggleLike(reply.commentId, currentUserId) },
                                    onDelete = { viewModel.deleteComment(reply.commentId) },
                                    onReply = { replyToComment = comment }, // Always reply to the parent thread
                                    onReport = {
                                        commentToReport = reply
                                        showReportDialog = true
                                    }
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        replyToComment?.let { replyTarget ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Replying to ${replyTarget.userName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { replyToComment = null }) {
                    Text(stringResource(R.string.quiz_cancel))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.ui_write_a_comment)) }
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    if (inputText.isNotBlank()) {
                        viewModel.postComment(
                            questionId = questionId,
                            userId = currentUserId,
                            userName = currentUserName,
                            text = inputText.trim(),
                            replyToId = replyToComment?.commentId
                        )
                        inputText = ""
                        replyToComment = null
                    }
                },
                enabled = inputText.isNotBlank()
            ) {
                Text(stringResource(R.string.ui_post))
            }
        }
    }
}

@Composable
fun CommentItem(
    comment: DiscussionComment,
    currentUserId: String,
    onLike: () -> Unit,
    onDelete: () -> Unit,
    onReply: () -> Unit,
    onReport: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = comment.userName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)

                Box {
                    IconButton(onClick = { expanded = true }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More Options")
                    }
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        if (comment.userId == currentUserId) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                onClick = {
                                    expanded = false
                                    onDelete()
                                },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_report)) },
                                onClick = {
                                    expanded = false
                                    onReport()
                                },
                                leadingIcon = { Icon(Icons.Filled.Report, contentDescription = null) }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = comment.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val isLiked = comment.votedUserIds.contains(currentUserId)
                IconButton(onClick = onLike, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.Gray
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text("${comment.likesCount}", style = MaterialTheme.typography.bodySmall)

                Spacer(modifier = Modifier.width(16.dp))

                IconButton(onClick = onReply, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Filled.Reply, contentDescription = "Reply", tint = Color.Gray)
                }
                Text(stringResource(R.string.ui_reply), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
        }
    }
}
