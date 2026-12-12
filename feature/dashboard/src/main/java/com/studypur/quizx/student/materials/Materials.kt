package com.studypur.quizx.student.materials

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.creator.content.ContentType
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun Materials(
    batchId: String,
    onContentClick: (String) -> Unit,
    viewModel: MaterialsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(batchId) { viewModel.load(batchId) }
    val state by viewModel.state.collectAsState()

    var expandedSubjects by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expandedChapters by remember { mutableStateOf<Set<String>>(emptySet()) }

    when {
        state.isLoading && state.subjects.isEmpty() -> LoadingState()
        state.error != null && state.subjects.isEmpty() -> ErrorState(
            isOffline = !NetworkUtils.isNetworkAvailable(context),
            description = "We couldn't load this batch's materials.",
            onRetry = { viewModel.load(batchId) }
        )
        state.subjects.isEmpty() -> EmptyState(
            title = "No materials yet",
            description = "The creator hasn't published any materials in this batch."
        )
        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.subjects, key = { it.subjectId }) { subject ->
                val isSubjectExpanded = expandedSubjects.contains(subject.subjectId)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clickable {
                            expandedSubjects = if (isSubjectExpanded)
                                expandedSubjects - subject.subjectId
                            else expandedSubjects + subject.subjectId
                        }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Subject: ${subject.name}",
                            style = MaterialTheme.typography.titleMedium
                        )

                        if (isSubjectExpanded) {
                            val subjectChapters = state.chaptersBySubject[subject.subjectId].orEmpty()
                            Spacer(modifier = Modifier.height(8.dp))

                            subjectChapters.forEach { chapter ->
                                val isChapterExpanded = expandedChapters.contains(chapter.chapterId)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, top = 8.dp)
                                ) {
                                    Text(
                                        text = "Chapter: ${chapter.name}",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier
                                            .clickable {
                                                expandedChapters = if (isChapterExpanded)
                                                    expandedChapters - chapter.chapterId
                                                else expandedChapters + chapter.chapterId
                                            }
                                            .padding(vertical = 4.dp)
                                            .fillMaxWidth()
                                    )

                                    if (isChapterExpanded) {
                                        val chapterContents =
                                            state.contentsByChapter[chapter.chapterId].orEmpty()
                                        chapterContents.forEach { content ->
                                            ContentRow(
                                                content = content,
                                                isEnrolled = state.isEnrolled,
                                                onClick = { onContentClick(content.contentId) }
                                            )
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
}

private fun ContentType.icon(): ImageVector = when (this) {
    ContentType.PDF -> Icons.Filled.PictureAsPdf
    ContentType.VIDEO -> Icons.Filled.PlayCircle
    ContentType.LIVE -> Icons.Filled.LiveTv
    ContentType.TEXT -> Icons.Filled.TextFields
    ContentType.UNKNOWN -> Icons.Filled.HelpOutline
}

private fun ContentType.label(): String = when (this) {
    ContentType.PDF -> "PDF"
    ContentType.VIDEO -> "Video"
    ContentType.LIVE -> "Live"
    ContentType.TEXT -> "Text"
    ContentType.UNKNOWN -> "Unknown"
}

@Composable
private fun ContentRow(
    content: Content,
    isEnrolled: Boolean,
    onClick: () -> Unit
) {
    val type = content.contentType
    val canAccess = isEnrolled || content.isFreePreview

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 8.dp)
            .clickable(enabled = canAccess, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (content.thumbnailUrl.isNotBlank()) {
            coil.compose.AsyncImage(content.thumbnailUrl, null, Modifier.width(72.dp).height(48.dp))
        } else Icon(
            imageVector = type.icon(),
            contentDescription = type.label(),
            tint = if (canAccess) MaterialTheme.colorScheme.primary
                   else MaterialTheme.colorScheme.outline
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = content.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = type.label(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        when {
            !canAccess -> Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Locked",
                tint = MaterialTheme.colorScheme.error
            )
            type == ContentType.LIVE -> AssistChipBadge(text = "Live", color = MaterialTheme.colorScheme.error)
            content.isFreePreview && !isEnrolled -> AssistChipBadge(text = "Preview", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun AssistChipBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        contentColor = color,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
