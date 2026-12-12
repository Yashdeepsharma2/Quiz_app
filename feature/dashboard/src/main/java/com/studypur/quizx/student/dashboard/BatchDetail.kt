package com.studypur.quizx.student.dashboard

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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Share
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun BatchDetail(
    batchId: String,
    onEnrollClick: (String) -> Unit,
    onPaymentClick: (String, Double) -> Unit = { _, _ -> },
    onViewMaterialsClick: (String) -> Unit = {},
    onViewQuizzesClick: (String) -> Unit = {},
    viewModel: BatchDetailViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(batchId) { viewModel.load(batchId) }
    val state by viewModel.state.collectAsState()

    when {
        state.isLoading -> LoadingState()
        state.error != null -> ErrorState(
            isOffline = !NetworkUtils.isNetworkAvailable(context),
            description = "We couldn't load this batch.",
            onRetry = { viewModel.load(batchId) }
        )
        state.batch == null -> EmptyState(
            title = "Batch not found",
            description = "This batch may have been removed by the creator."
        )
        else -> {
            // The `state.batch == null` branch above means we're
            // here only when batch is non-null; requireNotNull
            // surfaces the invariant clearly without `!!`.
            val current = requireNotNull(state.batch)
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                if (current.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = current.thumbnailUrl,
                        contentDescription = current.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        val shareUrl = "https://quizx.studypur.com/s/batch/${Uri.encode(batchId)}"
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Check out this batch on QuizX")
                            putExtra(Intent.EXTRA_TEXT, "Hey! I found this interesting batch on QuizX: ${current.title}. Check it out here: $shareUrl")
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share batch via"))
                    }) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share batch",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = viewModel::toggleBookmark) {
                        Icon(
                            imageVector = if (state.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (state.isBookmarked) "Remove batch bookmark" else "Bookmark batch",
                            tint = if (state.isBookmarked) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "Exam: ${current.examName}", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = current.description, style = MaterialTheme.typography.bodyLarge)
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = "Price: ₹${current.price}", style = MaterialTheme.typography.titleLarge)

                Spacer(modifier = Modifier.weight(1f))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Button(onClick = { onViewMaterialsClick(batchId) }) {
                        Text(stringResource(com.studypur.quizx.core.ui.R.string.batch_detail_materials))
                    }
                    Button(onClick = { onViewQuizzesClick(batchId) }) {
                        Text(stringResource(com.studypur.quizx.core.ui.R.string.batch_detail_quizzes))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val priceToPay = if (current.discountedPrice > 0) current.discountedPrice else current.price

                Button(
                    onClick = {
                        if (current.isPaid && priceToPay > 0) {
                            onPaymentClick(
                                com.studypur.quizx.payment.ItemId.Batch(batchId).raw,
                                priceToPay
                            )
                        } else {
                            onEnrollClick(batchId)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(
                        if (current.isPaid && priceToPay > 0)
                            stringResource(com.studypur.quizx.core.ui.R.string.batch_detail_buy_format, priceToPay.toString())
                        else
                            stringResource(com.studypur.quizx.core.ui.R.string.batch_detail_enroll_free)
                    )
                }
            }
        }
    }
}
