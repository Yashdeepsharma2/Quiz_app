package com.studypur.quizx.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportReplyUiItem(
    val replyId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: String,
    val message: String,
    val createdAtMillis: Long?
)

/** Shared conversation UI used by student tracking and creator moderation. */
@Composable
fun ReportReplyThreadDialog(
    reportLabel: String,
    currentUserId: String,
    replies: List<ReportReplyUiItem>,
    isLoading: Boolean,
    isSending: Boolean,
    error: String?,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(reportLabel) { mutableStateOf("") }
    var clearDraftAfterSend by rememberSaveable(reportLabel) { mutableStateOf(false) }
    LaunchedEffect(isSending, error) {
        if (clearDraftAfterSend && !isSending) {
            if (error == null) draft = ""
            clearDraftAfterSend = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conversation · $reportLabel") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (error != null) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 320.dp)) {
                    when {
                        isLoading && replies.isEmpty() ->
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        replies.isEmpty() ->
                            Text(
                                text = "No replies yet. Start the conversation with the report's creator.",
                                modifier = Modifier.align(Alignment.Center),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        else -> LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(replies, key = { it.replyId }) { reply ->
                                ReplyBubble(reply, isMine = reply.senderId == currentUserId)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(MAX_REPLY_LENGTH) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Write a reply") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSending
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val message = draft.trim()
                    if (message.isNotEmpty()) {
                        clearDraftAfterSend = true
                        onSend(message)
                    }
                },
                enabled = draft.isNotBlank() && !isSending
            ) {
                Text(if (isSending) "Sending…" else "Send reply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ReplyBubble(reply: ReportReplyUiItem, isMine: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 290.dp),
            shape = RoundedCornerShape(16.dp),
            color = if (isMine) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(
                    text = "${reply.senderName.ifBlank { "Quiz-X user" }} · ${roleLabel(reply.senderRole)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(reply.message, style = MaterialTheme.typography.bodyMedium)
                reply.createdAtMillis?.let { millis ->
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(Date(millis)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun roleLabel(role: String): String = when (role.uppercase()) {
    "OWNER" -> "Owner"
    "CREATOR" -> "Creator"
    else -> "Student"
}

private const val MAX_REPLY_LENGTH = 2000
