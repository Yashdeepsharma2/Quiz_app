package com.studypur.quizx.student.quiz

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun QuizReview(
    attemptId: String,
    viewModel: QuizReviewViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val currentUserId = GetSession.getUserId(context)

    LaunchedEffect(attemptId) { viewModel.load(attemptId, currentUserId) }
    val state by viewModel.state.collectAsState()

    var showReportDialog by remember { mutableStateOf<Question?>(null) }
    var reportReason by remember { mutableStateOf("") }
    var isSubmittingReport by remember { mutableStateOf(false) }
    var discussionQuestionId by remember { mutableStateOf<String?>(null) }
    var selectedSection by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var reviewLanguage by remember { mutableStateOf("English") }
    val sections = remember(state.rows) {
        state.rows.map { it.question.subject.trim().ifBlank { "General" } }.distinct()
    }
    val visibleRows = remember(state.rows, selectedSection, query) {
        val sectionRows = selectedSection?.let { section ->
            state.rows.filter { it.question.subject.trim().ifBlank { "General" } == section }
        } ?: state.rows
        val cleaned = query.trim()
        if (cleaned.isBlank()) {
            sectionRows
        } else {
            sectionRows.filter { row ->
                row.question.questionText.contains(cleaned, ignoreCase = true) ||
                    row.review.explanation.contains(cleaned, ignoreCase = true) ||
                    row.review.correctAnswer.contains(cleaned, ignoreCase = true) ||
                    row.review.selected.contains(cleaned, ignoreCase = true)
            }
        }
    }

    when {
        state.isLoading -> LoadingState()
        state.rows.isEmpty() -> EmptyState(
            title = "No review data",
            description = "We couldn't find a graded result for this attempt."
        )
        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.ui_search_review)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { 
                            if (reviewLanguage != "English") {
                                reviewLanguage = "English"
                                viewModel.translateReview("English")
                            }
                        },
                        enabled = !state.isTranslating
                    ) {
                        Text(stringResource(R.string.settings_language_english))
                    }
                    Button(
                        onClick = { 
                            if (reviewLanguage != "Hindi") {
                                reviewLanguage = "Hindi"
                                viewModel.translateReview("Hindi")
                            }
                        },
                        enabled = !state.isTranslating
                    ) {
                        Text(stringResource(R.string.settings_language_hindi))
                    }
                }
                if (state.isTranslating) {
                    Spacer(modifier = Modifier.height(8.dp))
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
                Text(
                    text = if (reviewLanguage == "Hindi") "रिव्यू सेक्शन" else "Review sections",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Button(onClick = { selectedSection = null }) {
                            Text(if (reviewLanguage == "Hindi") "सभी" else "All")
                        }
                    }
                    items(sections) { section ->
                        Button(onClick = { selectedSection = section }) {
                            Text(section)
                        }
                    }
                }
            }
            items(visibleRows, key = { it.question.questionId }) { row ->
                ReviewCard(
                    row = row,
                    attemptId = attemptId,
                    isBookmarked = state.bookmarkedQuestionIds.contains(row.question.questionId),
                    isInRevision = state.revisionQuestionIds.contains(row.question.questionId),
                    onToggleBookmark = {
                        if (currentUserId == null) {
                            showMessage("Sign in to bookmark questions.")
                            return@ReviewCard
                        }
                        viewModel.toggleBookmark(currentUserId, row) { e ->
                            showMessage("Bookmark failed: ${e.message ?: "unknown error"}")
                        }
                    },
                    onToggleRevision = {
                        if (currentUserId == null) {
                            showMessage("Sign in to save revision questions.")
                            return@ReviewCard
                        }
                        viewModel.toggleRevision(currentUserId, row) { e ->
                            showMessage("Revision save failed: ${e.message ?: "unknown error"}")
                        }
                    },
                    onReport = { showReportDialog = row.question },
                    onDiscuss = { discussionQuestionId = row.question.questionId },
                    query = query,
                    language = reviewLanguage
                )
            }
        }
    }

    if (discussionQuestionId != null && currentUserId != null) {
        val currentUserName = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.displayName ?: "Student"
        ModalBottomSheet(onDismissRequest = { discussionQuestionId = null }) {
            DiscussionForum(
                questionId = discussionQuestionId!!,
                currentUserId = currentUserId,
                currentUserName = currentUserName
            )
        }
    }

    val reportTarget = showReportDialog
    if (reportTarget != null) {
        AlertDialog(
            onDismissRequest = { showReportDialog = null },
            title = { Text(stringResource(R.string.ui_report_question)) },
            text = {
                Column {
                    Text(stringResource(R.string.ui_why_is_this_question_incorrect_confirm))
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reportReason,
                        onValueChange = { reportReason = it },
                        placeholder = { Text(stringResource(R.string.ui_e_g_wrong_answer_marked_typo_out_of_syllabus)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val userId = GetSession.getUserId(context) ?: return@Button
                        isSubmittingReport = true
                        viewModel.submitReport(
                            question = reportTarget,
                            reporterId = userId,
                            reason = reportReason,
                            onSuccess = {
                                isSubmittingReport = false
                                showReportDialog = null
                                reportReason = ""
                                showMessage("Report submitted.")
                            },
                            onError = {
                                isSubmittingReport = false
                                showMessage("Failed to submit report.")
                            }
                        )
                    },
                    enabled = !isSubmittingReport && reportReason.isNotBlank()
                ) {
                    Text(stringResource(R.string.quiz_submit))
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = null }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }
}

@Composable
private fun ReviewCard(
    row: ReviewRow,
    attemptId: String,
    isBookmarked: Boolean,
    isInRevision: Boolean,
    onToggleBookmark: () -> Unit,
    onToggleRevision: () -> Unit,
    onReport: () -> Unit,
    onDiscuss: () -> Unit,
    query: String,
    language: String
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cardColor = when (row.review.outcome) {
        "CORRECT" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        "WRONG" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val displayedAnswer = row.review.selected.ifBlank { "Not Answered" }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = row.question.questionText.highlightReview(query),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )

                Row {
                    IconButton(onClick = {
                        val prompt = """
                            Verify each option: which is correct and why, and which are incorrect and why.
                            Question: ${row.question.questionText}
                            Options: ${listOf(row.question.optionA, row.question.optionB, row.question.optionC, row.question.optionD).joinToString(", ")}
                            Correct Answer Given: ${row.review.correctAnswer}
                        """.trimIndent()
                        val encodedPrompt = java.net.URLEncoder.encode(prompt, "UTF-8")
                        val uri = android.net.Uri.parse("https://www.google.com/search?q=$encodedPrompt")
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                    }) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = "AI Verification via Google",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(onClick = onToggleBookmark) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark question",
                        tint = if (isBookmarked) MaterialTheme.colorScheme.primary
                               else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleRevision) {
                    Icon(
                        imageVector = if (isInRevision) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (isInRevision) "Remove from revision set" else "Save for revision",
                        tint = if (isInRevision) MaterialTheme.colorScheme.tertiary
                               else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                    IconButton(onClick = onReport) {
                        Icon(
                            Icons.Default.Report,
                            contentDescription = "Report Question",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDiscuss) {
                        Icon(
                            Icons.Default.Forum,
                            contentDescription = "Discussion Forum",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            // Some questions ship with a diagram URL on the public
            // Question doc. Render it inline so the review panel reads
            // exactly like the take-quiz view.
            if (row.question.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = row.question.imageUrl,
                    contentDescription = "Question diagram",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Text(text = "${if (language == "Hindi") "आपका उत्तर" else "Your Answer"}: $displayedAnswer")
            Text(
                text = "${if (language == "Hindi") "सही उत्तर" else "Correct Answer"}: ${row.review.correctAnswer}",
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "${if (language == "Hindi") "परिणाम" else "Outcome"}: ${row.review.outcome} · ${if (language == "Hindi") "अंक" else "Marks"}: ${row.review.marksAwarded}",
                style = MaterialTheme.typography.bodySmall
            )

            for (label in listOf("A", "B", "C", "D")) {
                val image = row.question.optionImage(label)
                if (image.isNotBlank()) {
                    Text(label)
                    QuizImage(image, label)
                }
            }
            if (row.review.explanationImage.isNotBlank()) {
                PrivateImage("explanation", attemptId, row.question.questionId)
            }
            if (row.review.explanation.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = buildAnnotatedString {
                        append(if (language == "Hindi") "व्याख्या: " else "Explanation: ")
                        append(row.review.explanation.highlightReview(query))
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun String.highlightReview(query: String): androidx.compose.ui.text.AnnotatedString {
    val cleaned = query.trim()
    if (cleaned.isBlank()) return androidx.compose.ui.text.AnnotatedString(this)
    val start = indexOf(cleaned, ignoreCase = true)
    if (start < 0) return androidx.compose.ui.text.AnnotatedString(this)
    return buildAnnotatedString {
        append(substring(0, start))
        withStyle(SpanStyle(background = androidx.compose.ui.graphics.Color.Yellow)) {
            append(substring(start, start + cleaned.length))
        }
        append(substring(start + cleaned.length))
    }
}
