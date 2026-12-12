package com.studypur.quizx.creator.batch

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun ViewSubjects(
    batchId: String,
    onAddSubjectClick: (String) -> Unit,
    onAddChapterClick: (String) -> Unit,
    onManageContentClick: (String) -> Unit,
    viewModel: ViewSubjectsViewModel = hiltViewModel()
) {
    LaunchedEffect(batchId) { viewModel.load(batchId) }
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = { onAddSubjectClick(batchId) },
            modifier = Modifier.padding(16.dp).fillMaxWidth()
        ) {
            Text(stringResource(R.string.ui_add_subject))
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.subjects.isEmpty() -> ErrorState(
                    title = "Couldn't load subjects",
                    description = state.error?.message,
                    onRetry = { viewModel.load(batchId) }
                )
                state.subjects.isEmpty() -> EmptyState(
                    title = "No subjects yet",
                    description = "Add the first subject to start organising lessons."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.subjects, key = { it.subjectId }) { subject ->
                        SubjectCard(
                            subject = subject,
                            chapters = state.chaptersBySubject[subject.subjectId].orEmpty(),
                            onAddChapterClick = onAddChapterClick,
                            onManageContentClick = onManageContentClick,
                            onMoveChapterUp = { chapterId -> viewModel.moveChapter(subject.subjectId, chapterId, true) },
                            onMoveChapterDown = { chapterId -> viewModel.moveChapter(subject.subjectId, chapterId, false) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectCard(
    subject: Subject,
    chapters: List<Chapter>,
    onAddChapterClick: (String) -> Unit,
    onManageContentClick: (String) -> Unit,
    onMoveChapterUp: (String) -> Unit,
    onMoveChapterDown: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "Subject: ${subject.name}", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onAddChapterClick(subject.subjectId) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_add_chapter_to_subject))
            }

            if (chapters.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                chapters.forEachIndexed { index, chapter ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "• ${chapter.name}")
                        Row {
                            androidx.compose.material3.IconButton(
                                onClick = { onMoveChapterUp(chapter.chapterId) },
                                enabled = index > 0
                            ) {
                                androidx.compose.material3.Icon(
                                    androidx.compose.material.icons.Icons.Default.ArrowUpward,
                                    contentDescription = "Move Up"
                                )
                            }
                            androidx.compose.material3.IconButton(
                                onClick = { onMoveChapterDown(chapter.chapterId) },
                                enabled = index < chapters.size - 1
                            ) {
                                androidx.compose.material3.Icon(
                                    androidx.compose.material.icons.Icons.Default.ArrowDownward,
                                    contentDescription = "Move Down"
                                )
                            }
                            TextButton(onClick = { onManageContentClick(chapter.chapterId) }) {
                                Text(stringResource(R.string.ui_manage_content))
                            }
                        }
                    }
                }
            }
        }
    }
}
