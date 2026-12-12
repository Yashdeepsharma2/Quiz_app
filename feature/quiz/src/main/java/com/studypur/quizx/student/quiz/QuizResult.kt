package com.studypur.quizx.student.quiz

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.result.ResultModel
import com.studypur.quizx.result.view.GetResult
import com.studypur.quizx.ui.state.AppMessage
import java.io.File
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.first
import com.studypur.quizx.auth.session.GetSession

@Composable
fun QuizResult(
    attemptId: String,
    onReviewClick: (String) -> Unit,
    onAnalysisClick: (String) -> Unit,
    viewModel: QuizResultViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    var result by remember { mutableStateOf<ResultModel?>(null) }
    var rank by remember { mutableIntStateOf(0) }
    var totalParticipants by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }

    val userId = GetSession.getUserId(context)
    val userName = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.displayName ?: "Student"

    var pending by remember(attemptId) { mutableStateOf(false) }
    var refresh by remember(attemptId) { mutableIntStateOf(0) }
    LaunchedEffect(attemptId, refresh, userId) {
        isLoading = true
        try {
            val dao = com.studypur.quizx.offline.db.AppDatabase.getDatabase(context).appDao()
            val queued = dao.observePending(requireNotNull(userId), attemptId)
            pending = queued.first()
            if (pending) {
                isLoading = false
                queued.first { !it }
                pending = false
                isLoading = true
            }
            val r = GetResult.getResult(attemptId)
            result = r
            if (r != null) {
                viewModel.loadUserRating(r.testId, userId)
                // Rank is computed on demand server-side rather than stored on
                // the result doc; this avoids O(N) rank rewrites per submission.
                try {
                    val resp = FirebaseFunctions.getInstance()
                        .getHttpsCallable("getMyRank")
                        .call(hashMapOf("testId" to r.testId))
                        .await()
                    val data = resp.data as? Map<*, *>
                    rank = (data?.get("rank") as? Number)?.toInt() ?: 0
                    totalParticipants = (data?.get("totalParticipants") as? Number)?.toInt() ?: 0
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Leave rank=0 on failure; UI will show "—" instead of a fake rank.
                    Logger.w("QuizResult", "rank lookup failed", e)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e("QuizResult", "load failed", e)
        }
        isLoading = false
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (result == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(androidx.compose.ui.res.stringResource(if (pending)
                    com.studypur.quizx.core.ui.R.string.quiz_pending
                    else com.studypur.quizx.core.ui.R.string.quiz_result_unavailable))
                Button(onClick = {
                    if (pending) com.studypur.quizx.offline.SyncManager.syncNow(context)
                    refresh++
                }) { Text(androidx.compose.ui.res.stringResource(com.studypur.quizx.core.ui.R.string.action_retry)) }
            }
        }
    } else {
        // The `else` branch only runs when result is non-null (the
        // outer `if (result == null) ...` covers the null case);
        // hoist into a local val so the four reads below smart-cast
        // through without needing `!!`.
        val r = requireNotNull(result)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.ui_test_result), style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(24.dp))

            Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Score: ${r.score} / ${r.totalMarks}", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    val rankLabel = if (rank > 0) {
                        if (totalParticipants > 0) "Best rank: #$rank of $totalParticipants" else "Best rank: #$rank"
                    } else "Best rank: —"
                    Text(rankLabel, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Accuracy: ${String.format("%.2f", r.accuracy)}%")
                    Spacer(modifier = Modifier.height(8.dp))
                    val timeTakenSecs = r.timeTaken / 1000
                    Text("Time Taken: ${String.format("%02d:%02d", timeTakenSecs / 60, timeTakenSecs % 60)}")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Correct: ${r.correctCount} | Wrong: ${r.wrongCount} | Skipped: ${r.skippedCount}")
                }
            }
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.ui_analytics_dashboard), style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    val attempted = r.correctCount + r.wrongCount
                    val totalQuestions = attempted + r.skippedCount
                    val avgTimeMs = if (totalQuestions > 0) r.timeTaken / totalQuestions else 0L
                    Text("Attempted: $attempted / $totalQuestions")
                    Text("Average time/question: ${avgTimeMs / 1000}s")
                    Text("Score percentage: ${String.format("%.2f", if (r.totalMarks > 0) (r.score / r.totalMarks) * 100 else 0.0)}%")
                    if (r.topicPerformance.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(stringResource(R.string.ui_topic_performance), style = MaterialTheme.typography.titleMedium)
                        r.topicPerformance.toList()
                            .sortedByDescending { it.second }
                            .take(5)
                            .forEach { (topic, accuracy) ->
                                Text("$topic: ${String.format("%.1f", accuracy)}%")
                            }
                    }
                    if (r.questionTimeMs.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(stringResource(R.string.ui_slowest_questions), style = MaterialTheme.typography.titleMedium)
                        r.questionTimeMs.toList()
                            .sortedByDescending { it.second }
                            .take(3)
                            .forEachIndexed { index, entry ->
                                Text("${index + 1}. ${entry.first.take(8)} — ${entry.second / 1000}s")
                            }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Rating and Review Section
            if (userId != null) {
                val ratingState by viewModel.state.collectAsState()
                var currentStars by remember { mutableIntStateOf(0) }
                var currentReview by remember { mutableStateOf("") }

                LaunchedEffect(ratingState.hasSubmittedRating) {
                    if (ratingState.hasSubmittedRating) {
                        currentStars = ratingState.existingRatingStars
                        currentReview = ratingState.existingReviewText
                    }
                }

                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (ratingState.hasSubmittedRating) "Your Rating" else "Rate this Quiz",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(horizontalArrangement = Arrangement.Center) {
                            for (i in 1..5) {
                                IconButton(onClick = {
                                    if (!ratingState.hasSubmittedRating) {
                                        currentStars = i
                                    }
                                }) {
                                    Icon(
                                        imageVector = if (i <= currentStars) Icons.Filled.Star else Icons.Filled.StarBorder,
                                        contentDescription = "Star $i",
                                        tint = if (i <= currentStars) Color(0xFFFFD700) else Color.Gray,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }

                        if (!ratingState.hasSubmittedRating) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = currentReview,
                                onValueChange = { currentReview = it },
                                placeholder = { Text(stringResource(R.string.ui_write_a_review_optional)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    viewModel.submitRating(
                                        quizId = r.testId,
                                        userId = userId,
                                        userName = userName,
                                        stars = currentStars,
                                        reviewText = currentReview.trim()
                                    )
                                    showMessage("Thank you for your rating!")
                                },
                                enabled = currentStars > 0 && !ratingState.isSubmittingRating,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (ratingState.isSubmittingRating) "Submitting..." else "Submit Rating")
                            }
                        } else if (currentReview.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(text = "Your review: \"$currentReview\"", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Button(onClick = { onReviewClick(attemptId) }) {
                    Text(stringResource(R.string.ui_review_answers))
                }
                Button(onClick = { onAnalysisClick(attemptId) }) {
                    Text(stringResource(R.string.ui_analysis))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                OutlinedButton(onClick = {
                    val file = exportResultPdf(context, r, rank, totalParticipants)
                    showMessage("Result PDF saved: ${file.name}")
                }) {
                    Text(stringResource(R.string.ui_download_pdf))
                }
                OutlinedButton(onClick = {
                    val file = exportCertificatePdf(context, r, rank)
                    showMessage("Certificate saved: ${file.name}")
                }) {
                    Text(stringResource(R.string.ui_certificate))
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

private fun exportResultPdf(
    context: Context,
    result: ResultModel,
    rank: Int,
    totalParticipants: Int
): File {
    val file = resultFile(context, "quiz_result_${result.attemptId}.pdf")
    val lines = buildList {
        add("QuizX Result Report")
        add("Attempt: ${result.attemptId}")
        add("Test: ${result.testId}")
        add("Score: ${result.score} / ${result.totalMarks}")
        add("Accuracy: ${String.format("%.2f", result.accuracy)}%")
        add("Best rank: ${if (rank > 0) "#$rank of $totalParticipants" else "—"}")
        add("Correct: ${result.correctCount}  Wrong: ${result.wrongCount}  Skipped: ${result.skippedCount}")
        add("Time: ${result.timeTaken / 1000}s")
        if (result.topicPerformance.isNotEmpty()) {
            add("")
            add("Topic Performance")
            result.topicPerformance.forEach { (topic, accuracy) ->
                add("$topic: ${String.format("%.1f", accuracy)}%")
            }
        }
    }
    writeSimplePdf(file, lines)
    return file
}

private fun exportCertificatePdf(
    context: Context,
    result: ResultModel,
    rank: Int
): File {
    val file = resultFile(context, "quiz_certificate_${result.attemptId}.pdf")
    val percentage = if (result.totalMarks > 0) (result.score / result.totalMarks) * 100 else 0.0
    writeSimplePdf(
        file,
        listOf(
            "QuizX Certificate of Achievement",
            "",
            "Awarded for completing quiz ${result.testId}",
            "Score: ${result.score} / ${result.totalMarks}",
            "Percentage: ${String.format("%.2f", percentage)}%",
            "Accuracy: ${String.format("%.2f", result.accuracy)}%",
            "Best rank: ${if (rank > 0) "#$rank" else "—"}",
            "",
            "Generated by QuizX"
        )
    )
    return file
}

private fun resultFile(context: Context, name: String): File {
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        ?: context.filesDir
    dir.mkdirs()
    return File(dir, name.replace(Regex("[^A-Za-z0-9_.-]"), "_"))
}

private fun writeSimplePdf(file: File, lines: List<String>) {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val paint = Paint().apply {
        textSize = 16f
        isAntiAlias = true
    }
    var y = 64f
    lines.forEach { line ->
        page.canvas.drawText(line.take(80), 48f, y, paint)
        y += 28f
    }
    document.finishPage(page)
    file.outputStream().use { document.writeTo(it) }
    document.close()
}
