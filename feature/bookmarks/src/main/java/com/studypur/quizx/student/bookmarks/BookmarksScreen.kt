package com.studypur.quizx.student.bookmarks

import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    viewModel: BookmarksViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.bind(userId) }
    val state by viewModel.state.collectAsState()
    val visibleItems = state.items
        .filter { bookmark ->
            when (state.filter) {
                BookmarkFilter.ALL -> true
                BookmarkFilter.QUESTIONS -> bookmark.typeEnum == BookmarkType.QUESTION
                BookmarkFilter.QUIZZES -> bookmark.typeEnum == BookmarkType.QUIZ
                BookmarkFilter.BATCHES -> bookmark.typeEnum == BookmarkType.BATCH
                BookmarkFilter.REVISION -> bookmark.inRevisionSet
            }
        }
        .filter { bookmark ->
            val q = state.query.trim()
            q.isBlank() ||
                bookmark.displayTitle.contains(q, ignoreCase = true) ||
                bookmark.questionText.contains(q, ignoreCase = true) ||
                bookmark.explanation.contains(q, ignoreCase = true)
        }

    when {
        state.isLoading -> LoadingState()
        state.error != null -> ErrorState(
            title = "Couldn't load bookmarks",
            description = state.error?.message
        )
        state.items.isEmpty() -> EmptyState(
            title = "No bookmarks yet",
            description = "Tap the bookmark icon on any question in your quiz reviews to save it here."
        )
        else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    label = { Text(stringResource(R.string.ui_search_saved_items)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BookmarkFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = state.filter == filter,
                            onClick = { viewModel.setFilter(filter) },
                            label = { Text(filter.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            if (visibleItems.isEmpty()) {
                item {
                    EmptyState(
                        title = "No matching saved items",
                        description = "Try a different filter or search term."
                    )
                }
            }
            items(visibleItems) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (item.typeEnum) {
                                        BookmarkType.QUESTION -> "Question"
                                        BookmarkType.QUIZ -> "Quiz"
                                        BookmarkType.BATCH -> "Batch"
                                    } + if (item.inRevisionSet) " · Revision" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (item.displayTitle.isNotBlank()) {
                                    Text(
                                        text = item.displayTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                                Text(
                                    text = item.questionText.ifBlank { item.displayTitle },
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            IconButton(onClick = { viewModel.remove(item) }) {
                                Icon(
                                    Icons.Outlined.BookmarkRemove,
                                    contentDescription = "Remove bookmark"
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        if (item.optionA.isNotBlank()) Text("A. ${item.optionA}")
                        if (item.optionB.isNotBlank()) Text("B. ${item.optionB}")
                        if (item.optionC.isNotBlank()) Text("C. ${item.optionC}")
                        if (item.optionD.isNotBlank()) Text("D. ${item.optionD}")

                        if (item.correctAnswer.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Answer: ${item.correctAnswer}",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        if (item.explanation.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.explanation,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
            // "Load older" footer — visible whenever there's at least one
            // bookmark and we haven't paged to the end yet. Tapping triggers
            // the cursor-based loadOlder fetch in the VM.
            if (!state.endReached) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isLoadingMore) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(20.dp)
                            )
                        } else {
                            OutlinedButton(onClick = { viewModel.loadMore() }) {
                                Text(
                                    stringResource(
                                        com.studypur.quizx.core.ui.R.string.pagination_load_older_bookmarks
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
