package com.studypur.quizx.student.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun BatchList(
    onBatchClick: (String) -> Unit,
    viewModel: BatchListViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    when {
        state.isLoading && state.batches.isEmpty() -> LoadingState()
        state.error != null && state.batches.isEmpty() -> ErrorState(
            isOffline = !NetworkUtils.isNetworkAvailable(context),
            description = "We couldn't load batches.",
            onRetry = viewModel::load
        )
        state.batches.isEmpty() -> EmptyState(
            title = "No batches yet",
            description = "Once creators publish a batch it will appear here."
        )
        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.batches) { batch ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clickable { onBatchClick(batch.batchId) }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Render the batch thumbnail when the creator
                        // configured one. Coil handles HTTP caching, image
                        // decoding, and placeholder/error states off the
                        // main thread.
                        if (batch.thumbnailUrl.isNotBlank()) {
                            AsyncImage(
                                model = batch.thumbnailUrl,
                                contentDescription = batch.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = batch.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = "Exam: ${batch.examName}")
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Price: ₹${batch.price}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
