package com.studypur.quizx.student.purchases

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyCoursesScreen(
    onCourseClick: (String) -> Unit,
    viewModel: MyCoursesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_my_courses), fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null -> ErrorState(
                    isOffline = !NetworkUtils.isNetworkAvailable(context),
                    description = "We couldn't load your courses.",
                    onRetry = { viewModel.load(userId) }
                )
                state.batches.isEmpty() -> EmptyState(
                    title = "No courses yet",
                    description = "Browse the dashboard to find a batch and enrol."
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(state.batches, key = { it.batchId }) { batch ->
                        CourseItemCard(batch) { onCourseClick(batch.batchId) }
                    }
                }
            }
        }
    }
}

@Composable
fun CourseItemCard(batch: Batch, onClick: () -> Unit) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    // Per-course progress is fetched through CourseProgressTracker —
    // a thin facade over EnrollmentRepository.getCourseProgress. We
    // do this per-item rather than batching in MyCoursesViewModel
    // because the LazyColumn renders an unknown number of items and
    // the cost is one tiny doc read each.
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(batch.batchId) {
        progress = CourseProgressTracker.getProgress(context, userId, batch.batchId)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = batch.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Exam: ${batch.examName}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${(progress * 100).toInt()}% Completed",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
