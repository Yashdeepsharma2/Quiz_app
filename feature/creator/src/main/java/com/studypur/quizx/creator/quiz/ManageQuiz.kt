package com.studypur.quizx.creator.quiz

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun ManageQuiz(
    batchId: String,
    onAddQuestionClick: (String) -> Unit,
    onHostLiveClick: (String) -> Unit = {},
    onEditTestClick: (String) -> Unit = {},
    onManageQuestionsClick: (String) -> Unit = {},
    viewModel: ManageQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(batchId) { viewModel.load(batchId) }
    val state by viewModel.state.collectAsState()

    var deletingTest by remember { mutableStateOf<TestModel?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        val filteredTests = state.tests.filter {
            it.title.contains(state.searchQuery, ignoreCase = true)
        }.let { list ->
            when (state.sortOrder) {
                "A-Z" -> list.sortedBy { it.title.lowercase() }
                "Most Attempts" -> list.sortedByDescending { it.attemptCount }
                else -> list.sortedByDescending { it.createdAt }
            }
        }

        Text(
            "Manage Quizzes",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(16.dp)
        )

        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.updateSearchQuery(it) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Search by title...") },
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
                    listOf("Newest", "A-Z", "Most Attempts").forEach { option ->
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

        Spacer(modifier = Modifier.height(16.dp))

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
                    description = "Try a different search term."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filteredTests, key = { it.testId }) { test ->
                        TestRow(
                            test = test,
                            isSelected = state.selectedTestIds.contains(test.testId),
                            isWorking = state.workingOn == test.testId,
                            onToggleSelection = { viewModel.toggleTestSelection(test.testId) },
                            onTogglePin = { viewModel.togglePin(test.testId, !test.isPinned) },
                            onAddQuestion = { onAddQuestionClick(test.testId) },
                            onManageQuestions = { onManageQuestionsClick(test.testId) },
                            onHostLive = { onHostLiveClick(test.testId) },
                            onEdit = { onEditTestClick(test.testId) },
                            onDuplicate = {
                                val userId = GetSession.getUserId(context) ?: return@TestRow
                                viewModel.duplicate(test.testId, userId)
                            },
                            onTranslate = { targetLang ->
                                val userId = GetSession.getUserId(context) ?: return@TestRow
                                viewModel.translateQuiz(test.testId, userId, targetLang)
                            },
                            onDeleteRequest = { deletingTest = test }
                        )
                    }
                }
            }
        }
    }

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
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTest = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TestRow(
    test: TestModel,
    isSelected: Boolean,
    isWorking: Boolean,
    onToggleSelection: () -> Unit,
    onTogglePin: () -> Unit,
    onAddQuestion: () -> Unit,
    onManageQuestions: () -> Unit,
    onHostLive: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onTranslate: (String) -> Unit,
    onDeleteRequest: () -> Unit
) {
    var translateMenuExpanded by remember { mutableStateOf(false) }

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
                Button(onClick = onAddQuestion, modifier = Modifier.weight(1f)) { Text("Add") }
                OutlinedButton(onClick = onManageQuestions, modifier = Modifier.weight(1f)) { Text("Manage") }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onHostLive, modifier = Modifier.fillMaxWidth()) {
                Text("Host Live Quiz")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(enabled = !isWorking, onClick = onDuplicate) {
                    Text(if (isWorking) "Working..." else "Duplicate")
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
                TextButton(
                    onClick = onDeleteRequest,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Delete") }
            }
        }
    }
}
