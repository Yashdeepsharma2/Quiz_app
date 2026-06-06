package com.studypur.quizx.creator.questions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.creator.components.RichTextDisplay
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Lists all questions for a given test so the creator can review what's there
 * and delete bad rows. Editing is intentionally minimal in the first cut: we
 * support deletion of individual questions (paired removal of the public +
 * private docs) and link out to AddQuestion for net-new additions. Inline
 * edit of question text / options is a follow-up — needs careful handling of
 * the questionsPrivate doc and a separate compose form.
 */
@Composable
fun ManageQuestions(
    testId: String,
    onAddQuestionsClick: () -> Unit,
    viewModel: ManageQuestionsViewModel = hiltViewModel()
) {
    val showMessage = AppMessage.show()
    LaunchedEffect(testId) { viewModel.load(testId) }
    val state by viewModel.state.collectAsState()
    val questions = state.questions
    val isLoading = state.isLoading
    val loadError = state.error
    val workingOn = state.workingOn
    var deletingQuestion by remember { mutableStateOf<Question?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Manage Questions", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onAddQuestionsClick) { Text("Add") }
        }

        when {
            isLoading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) { LoadingState() }

            loadError != null -> ErrorState(
                title = "Couldn't load questions",
                description = loadError?.message,
                onRetry = { viewModel.load(testId) }
            )

            questions.isEmpty() -> EmptyState(
                title = "No questions yet",
                description = "Add questions manually, paste raw text, or upload a ZIP.",
                actionLabel = "Add questions",
                onAction = onAddQuestionsClick
            )

            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(questions, key = { it.questionId }) { q ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            RichTextDisplay(text = q.questionText)
                            Spacer(Modifier.height(8.dp))

                            when (q.type) {
                                "COLUMN_MATCH" -> {
                                    q.matchPairs.forEach { (k, v) ->
                                        Text("• $k -> $v", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                "STATEMENT" -> {
                                    q.statements.forEachIndexed { i, s ->
                                        Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    if (q.optionA.isNotBlank()) Text("A. ${q.optionA}")
                                    if (q.optionB.isNotBlank()) Text("B. ${q.optionB}")
                                    if (q.optionC.isNotBlank()) Text("C. ${q.optionC}")
                                    if (q.optionD.isNotBlank()) Text("D. ${q.optionD}")
                                }
                                else -> { // MULTIPLE_CHOICE or TRUE_FALSE
                                    if (q.optionA.isNotBlank()) Text("A. ${q.optionA}")
                                    if (q.optionB.isNotBlank()) Text("B. ${q.optionB}")
                                    if (q.optionC.isNotBlank()) Text("C. ${q.optionC}")
                                    if (q.optionD.isNotBlank()) Text("D. ${q.optionD}")
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    if (q.topic.isNotBlank()) {
                                        Text(
                                            text = q.topic,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "+${q.marks}  /  -${q.negativeMarks}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    enabled = workingOn != q.questionId,
                                    onClick = { deletingQuestion = q },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(if (workingOn == q.questionId) "Deleting..." else "Delete")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deletingQuestion?.let { q ->
        AlertDialog(
            onDismissRequest = { deletingQuestion = null },
            title = { Text("Delete this question?") },
            text = { Text("Both the public question and its answer key will be removed. Past student attempts that referenced this question will keep their cached review entries.") },
            confirmButton = {
                TextButton(onClick = {
                    val qid = q.questionId
                    deletingQuestion = null
                    viewModel.delete(qid) { e ->
                        showMessage("Delete failed: ${e.message ?: "unknown error"}")
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingQuestion = null }) { Text("Cancel") }
            }
        )
    }
}
