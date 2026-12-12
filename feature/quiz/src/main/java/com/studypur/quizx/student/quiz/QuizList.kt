package com.studypur.quizx.student.quiz

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.payment.ItemId
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizList(
    batchId: String?,
    onStartTestClick: (String, String) -> Unit,
    onPaymentClick: (String, Double) -> Unit = { _, _ -> },
    onBattleClick: (String) -> Unit = {},
    onTeamQuizClick: (String) -> Unit = {},
    onJoinTeamQuizClick: () -> Unit = {},
    viewModel: QuizListViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(batchId) { viewModel.load(batchId) }
    val state by viewModel.state.collectAsState()
    var previewTarget by remember { mutableStateOf<TestModel?>(null) }
    var previewNeedsPurchase by remember { mutableStateOf(false) }
    var selectedLanguage by remember { mutableStateOf("English") }

    when {
        state.isLoading -> LoadingState()
        state.error != null && state.tests.isEmpty() -> ErrorState(
            isOffline = !NetworkUtils.isNetworkAvailable(context),
            description = "We couldn't load tests for this batch.",
            onRetry = { viewModel.load(batchId) }
        )
        state.tests.isEmpty() -> EmptyState(
            title = "No tests yet",
            description = "Once a creator publishes tests in this batch they'll show up here."
        )
        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                OutlinedButton(
                    onClick = onJoinTeamQuizClick,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.ui_join_team_quiz_room))
                }
            }
            items(state.tests, key = { it.testId }) { test ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (test.thumbnailUrl.isNotBlank()) {
                            coil.compose.AsyncImage(test.thumbnailUrl, null, Modifier.fillMaxWidth().height(140.dp))
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = test.title,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                val shareUrl = "https://quizx.studypur.com/s/test/${Uri.encode(test.testId)}"
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Check out this mock test on QuizX")
                                    putExtra(Intent.EXTRA_TEXT, "Try ${test.title} on QuizX: $shareUrl")
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share test via"))
                            }) {
                                Icon(Icons.Default.Share, contentDescription = "Share test")
                            }
                            val isBookmarked = state.bookmarkedTestIds.contains(test.testId)
                            IconButton(onClick = { viewModel.toggleBookmark(test) }) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = if (isBookmarked) "Remove quiz bookmark" else "Bookmark quiz",
                                    tint = if (isBookmarked) MaterialTheme.colorScheme.primary
                                           else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(text = "Duration: ${test.duration} mins")
                        Text(text = "Total Marks: ${test.totalMarks}")
                        Spacer(modifier = Modifier.height(8.dp))

                        val isBought = state.accessedTestIds.contains(test.testId)
                        val needsPurchase = test.isPaid && !isBought && !test.isDemo
                        val displayPrice = if (test.discountedPrice > 0) test.discountedPrice else test.price

                        Button(
                            onClick = {
                                previewTarget = test
                                previewNeedsPurchase = needsPurchase
                                selectedLanguage = "English"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (needsPurchase) "Preview & Buy" else "Preview & Start")
                        }

                        if (!needsPurchase) {
                            Spacer(modifier = Modifier.height(8.dp))
                            // Battle is a 1v1 mode that reuses this test's question pool.
                            // Gated behind "owns the test" so paid content stays paid.
                            OutlinedButton(
                                onClick = { onBattleClick(test.testId) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.ui_challenge_in_battle))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { onTeamQuizClick(test.testId) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.ui_create_team_quiz))
                            }
                        }
                    }
                }
            }
        }
    }

    val preview = previewTarget
    if (preview != null) {
        val displayPrice = if (preview.discountedPrice > 0) preview.discountedPrice else preview.price
        AlertDialog(
            onDismissRequest = { previewTarget = null },
            title = { Text(preview.title) },
            text = {
                Column {
                    Text(preview.description.ifBlank { "No description available." })
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Duration: ${preview.duration} mins")
                    Text("Questions: ${preview.totalQuestions}")
                    Text("Total Marks: ${preview.totalMarks}")
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.ui_choose_quiz_language), style = MaterialTheme.typography.titleSmall)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        FilterChip(
                            selected = selectedLanguage == "English",
                            onClick = { selectedLanguage = "English" },
                            label = { Text(stringResource(R.string.settings_language_english)) }
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        FilterChip(
                            selected = selectedLanguage == "Hindi",
                            onClick = { selectedLanguage = "Hindi" },
                            label = { Text(stringResource(R.string.settings_language_hindi)) }
                        )
                    }
                    if (previewNeedsPurchase) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(stringResource(R.string.ui_preview_only_purchase_is_required_before_attempting))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        previewTarget = null
                        if (previewNeedsPurchase) {
                            onPaymentClick(ItemId.Test(preview.testId).raw, displayPrice)
                        } else {
                            onStartTestClick(preview.testId, selectedLanguage)
                        }
                    }
                ) {
                    Text(if (previewNeedsPurchase) "Buy for ₹$displayPrice" else "Start in $selectedLanguage")
                }
            },
            dismissButton = {
                TextButton(onClick = { previewTarget = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}
