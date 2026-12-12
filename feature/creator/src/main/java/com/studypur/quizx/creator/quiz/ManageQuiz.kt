package com.studypur.quizx.creator.quiz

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageQuiz(
    batchId: String,
    onAddQuestionClick: (String) -> Unit,
    onHostLiveClick: (String) -> Unit = {},
    onEditTestClick: (String) -> Unit = {},
    onManageQuestionsClick: (String) -> Unit = {},
    onManageAttemptsClick: (String) -> Unit = {},
    viewModel: ManageQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context)
    LaunchedEffect(batchId) { viewModel.load(batchId) }
    LaunchedEffect(userId) {
        if (userId != null) viewModel.loadSeries(userId)
    }
    val state by viewModel.state.collectAsState()

    var deletingTest by remember { mutableStateOf<TestModel?>(null) }
    // Duplicate confirmation dialog state
    var duplicatingTest by remember { mutableStateOf<TestModel?>(null) }
    var duplicateTitle by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        // Apply active filters, then search, then sort
        val filteredTests = state.tests.filter { test ->
            val matchesSearch = test.title.contains(state.searchQuery, ignoreCase = true)
            val matchesFilters = state.activeFilters.all { filter ->
                when (filter) {
                    QuizFilter.DEMO -> test.isDemo
                    QuizFilter.PAID -> test.isPaid
                    QuizFilter.PINNED -> test.isPinned
                }
            }
            matchesSearch && matchesFilters
        }.let { list ->
            when (state.sortOrder) {
                "A-Z" -> list.sortedBy { it.title.lowercase() }
                "Most Attempts" -> list.sortedByDescending { it.attemptCount }
                "Least Attempts" -> list.sortedBy { it.attemptCount }
                else -> list.sortedByDescending { it.createdAt }
            }
        }

        Text(
            "Manage Quizzes",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(16.dp)
        )

        // Search + Sort + Bulk Delete row
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.updateSearchQuery(it) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.ui_search_by_title)) },
                singleLine = true
            )

            Spacer(modifier = Modifier.width(8.dp))
            var sortMenuExpanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { sortMenuExpanded = true }) {
                    Text(state.sortOrder)
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    listOf("Newest", "A-Z", "Most Attempts", "Least Attempts").forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                viewModel.updateSortOrder(option)
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }

            if (state.selectedTestIds.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { viewModel.bulkDeleteSelected() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (state.isBulkDeleting) "Deleting..." else "Delete (${state.selectedTestIds.size})")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Filter chips row
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = state.activeFilters.contains(QuizFilter.DEMO),
                    onClick = { viewModel.toggleFilter(QuizFilter.DEMO) },
                    label = { Text(stringResource(R.string.ui_demo)) }
                )
            }
            item {
                FilterChip(
                    selected = state.activeFilters.contains(QuizFilter.PAID),
                    onClick = { viewModel.toggleFilter(QuizFilter.PAID) },
                    label = { Text(stringResource(R.string.ui_paid)) }
                )
            }
            item {
                FilterChip(
                    selected = state.activeFilters.contains(QuizFilter.PINNED),
                    onClick = { viewModel.toggleFilter(QuizFilter.PINNED) },
                    label = { Text(stringResource(R.string.ui_pinned)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Select All / Deselect All row
        if (filteredTests.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val allSelected = filteredTests.all { state.selectedTestIds.contains(it.testId) }
                Checkbox(
                    checked = allSelected,
                    onCheckedChange = {
                        if (allSelected) viewModel.deselectAll()
                        else viewModel.selectAll(filteredTests.map { it.testId })
                    }
                )
                Text(
                    text = if (allSelected) "Deselect All" else "Select All (${filteredTests.size})",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.tests.isEmpty() -> ErrorState(
                    title = "Couldn't load quizzes",
                    description = state.error?.message,
                    onRetry = { viewModel.load(batchId) }
                )
                state.tests.isEmpty() -> EmptyState(
                    title = "No quizzes yet",
                    description = "Create your first quiz from the batch dashboard."
                )
                filteredTests.isEmpty() -> EmptyState(
                    title = "No matches",
                    description = "Try a different search term or filter."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filteredTests, key = { it.testId }) { test ->
                        TestRow(
                            test = test,
                            isSelected = state.selectedTestIds.contains(test.testId),
                            isWorking = state.workingOn == test.testId,
                            availableSeries = state.availableSeries,
                            onToggleSelection = { viewModel.toggleTestSelection(test.testId) },
                            onTogglePin = { viewModel.togglePin(test.testId, !test.isPinned) },
                            onToggleDemo = { viewModel.toggleDemo(test.testId, !test.isDemo) },
                            onAddQuestion = { onAddQuestionClick(test.testId) },
                            onManageQuestions = { onManageQuestionsClick(test.testId) },
                            onHostLive = { onHostLiveClick(test.testId) },
                            onManageAttempts = { onManageAttemptsClick(test.testId) },
                            onEdit = { onEditTestClick(test.testId) },
                            onDuplicateRequest = {
                                duplicateTitle = "${test.title} (Copy)"
                                duplicatingTest = test
                            },
                            onCloneToSeries = { seriesId ->
                                val uid = GetSession.getUserId(context) ?: return@TestRow
                                viewModel.cloneToSeries(test.testId, seriesId, uid)
                            },
                            onTranslate = { targetLang ->
                                val uid = GetSession.getUserId(context) ?: return@TestRow
                                viewModel.translateQuiz(test.testId, uid, targetLang)
                            },
                            onDeleteRequest = { deletingTest = test }
                        )
                    }
                }
            }
        }
    }

    // ---- Delete confirmation dialog ----
    deletingTest?.let { test ->
        AlertDialog(
            onDismissRequest = { deletingTest = null },
            title = { Text("Delete \"${test.title}\"?") },
            text = {
                Text(
                    "All questions belonging to this test will be removed. " +
                        "Past student attempts and results will be preserved."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val testId = test.testId
                    deletingTest = null
                    viewModel.delete(testId)
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTest = null }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }

    // ---- Duplicate confirmation dialog ----
    duplicatingTest?.let { test ->
        AlertDialog(
            onDismissRequest = { duplicatingTest = null },
            title = { Text(stringResource(R.string.ui_duplicate_quiz)) },
            text = {
                Column {
                    Text(
                        "This will clone \"${test.title}\" along with all its questions and settings.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Questions: ${test.totalQuestions} • Duration: ${test.duration} mins")
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = duplicateTitle,
                        onValueChange = { duplicateTitle = it },
                        label = { Text(stringResource(R.string.ui_clone_title)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = duplicateTitle.isNotBlank(),
                    onClick = {
                        val sourceId = test.testId
                        val title = duplicateTitle.trim()
                        duplicatingTest = null
                        val uid = GetSession.getUserId(context) ?: return@TextButton
                        viewModel.duplicate(sourceId, uid, title)
                    }
                ) {
                    Text(stringResource(R.string.ui_duplicate))
                }
            },
            dismissButton = {
                TextButton(onClick = { duplicatingTest = null }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TestRow(
    test: TestModel,
    isSelected: Boolean,
    isWorking: Boolean,
    availableSeries: List<com.studypur.quizx.creator.series.SeriesModel>,
    onToggleSelection: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleDemo: () -> Unit,
    onAddQuestion: () -> Unit,
    onManageQuestions: () -> Unit,
    onHostLive: () -> Unit,
    onManageAttempts: () -> Unit,
    onEdit: () -> Unit,
    onDuplicateRequest: () -> Unit,
    onCloneToSeries: (String) -> Unit,
    onTranslate: (String) -> Unit,
    onDeleteRequest: () -> Unit
) {
    var translateMenuExpanded by remember { mutableStateOf(false) }
    var seriesMenuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isSelected, onCheckedChange = { onToggleSelection() })
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Test: ${test.title}", style = MaterialTheme.typography.titleMedium)
                    // Status badges
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (test.isDemo) {
                            AssistChip(
                                onClick = onToggleDemo,
                                label = { Text(stringResource(R.string.ui_demo), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        if (test.isPaid) {
                            AssistChip(
                                onClick = {},
                                label = { Text(stringResource(R.string.ui_paid), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = if (test.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = "Pin Quiz",
                        tint = if (test.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddQuestion, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.ui_add)) }
                OutlinedButton(onClick = onManageQuestions, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.ui_manage)) }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onHostLive, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_host_live))
                }
                OutlinedButton(onClick = onManageAttempts, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_manage_attempts))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onEdit) { Text(stringResource(R.string.action_edit)) }
                TextButton(enabled = !isWorking, onClick = onDuplicateRequest) {
                    Text(if (isWorking) "Working..." else "Duplicate")
                }
                // Clone to Series dropdown
                if (availableSeries.isNotEmpty()) {
                    Box {
                        TextButton(enabled = !isWorking, onClick = { seriesMenuExpanded = true }) {
                            Text(stringResource(R.string.ui_to_series))
                        }
                        DropdownMenu(
                            expanded = seriesMenuExpanded,
                            onDismissRequest = { seriesMenuExpanded = false }
                        ) {
                            availableSeries.forEach { series ->
                                DropdownMenuItem(
                                    text = { Text(series.title) },
                                    onClick = {
                                        onCloneToSeries(series.seriesId)
                                        seriesMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                Box {
                    TextButton(enabled = !isWorking, onClick = { translateMenuExpanded = true }) {
                        Text(if (isWorking) "Translating..." else "Translate")
                    }
                    DropdownMenu(
                        expanded = translateMenuExpanded,
                        onDismissRequest = { translateMenuExpanded = false }
                    ) {
                        listOf("Hindi", "Spanish", "French", "German", "Chinese").forEach { lang ->
                            DropdownMenuItem(
                                text = { Text(lang) },
                                onClick = {
                                    onTranslate(lang)
                                    translateMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            // Bottom row: Demo toggle + Delete
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onToggleDemo) {
                    Text(if (test.isDemo) "Unmark Demo" else "Mark Demo")
                }
                TextButton(
                    onClick = onDeleteRequest,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(stringResource(R.string.action_delete)) }
            }
        }
    }
}
