package com.studypur.quizx.creator.content

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun ManageContent(
    chapterId: String,
    onUploadContentClick: () -> Unit,
    viewModel: ManageContentViewModel = hiltViewModel()
) {
    LaunchedEffect(chapterId) { viewModel.load(chapterId) }
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = onUploadContentClick,
            modifier = Modifier.padding(16.dp).fillMaxWidth()
        ) {
            Text(stringResource(R.string.ui_upload_new_content))
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.contents.isEmpty() -> ErrorState(
                    title = "Couldn't load content",
                    description = state.error?.message,
                    onRetry = { viewModel.load(chapterId) }
                )
                state.contents.isEmpty() -> EmptyState(
                    title = "No content yet",
                    description = "Upload your first PDF, video, or live class.",
                    actionLabel = "Upload",
                    onAction = onUploadContentClick
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.contents, key = { it.contentId }) { content ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(text = content.title, style = MaterialTheme.typography.titleMedium)
                                Text(text = "Type: ${content.type}")
                                if (content.isFreePreview) {
                                    Text(
                                        text = "Free Preview",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = { viewModel.delete(content.contentId) }) {
                                        Text(stringResource(R.string.action_delete))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
