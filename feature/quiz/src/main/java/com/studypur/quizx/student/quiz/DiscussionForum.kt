package com.studypur.quizx.student.quiz

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Reply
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
                Text("No comments yet. Start the discussion!")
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
                        onReply = { replyToComment = comment }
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
                                    onReply = { replyToComment = comment } // Always reply to the parent thread
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        }

        Divider()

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
                    Text("Cancel")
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
                placeholder = { Text("Write a comment...") }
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
                Text("Post")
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
    onReply: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = comment.userName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                if (comment.userId == currentUserId) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete Comment", tint = MaterialTheme.colorScheme.error)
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
                Text("Reply", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
        }
    }
}
