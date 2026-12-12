package com.studypur.quizx.creator.batch

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.runtime.setValue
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun ManageBatches(
    onCreateBatchClick: () -> Unit,
    onAddSubjectClick: (String) -> Unit = {},
    onCreateQuizClick: (String) -> Unit = {},
    onEditBatchClick: (String) -> Unit = {},
    viewModel: ManageBatchesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()

    var showEditFolderDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var folderRenameText by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var showBatchFolderDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<com.studypur.quizx.creator.batch.Batch?>(null) }
    var batchFolderText by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var showAddQuizModal by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var selectedTestIds by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(setOf<String>()) }
    val userTests by viewModel.userTests.collectAsState()
    val isAddingQuizzes by viewModel.isAddingQuizzes.collectAsState()

    LaunchedEffect(showAddQuizModal) {
        if (showAddQuizModal != null) {
            viewModel.loadUserTests(userId)
            selectedTestIds = emptySet()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = onCreateBatchClick,
            modifier = Modifier.padding(16.dp).fillMaxWidth()
        ) {
            Text(stringResource(R.string.ui_create_new_batch))
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.batches.isEmpty() -> ErrorState(
                    title = "Couldn't load batches",
                    description = state.error?.message,
                    onRetry = { viewModel.load(userId) }
                )
                state.batches.isEmpty() -> EmptyState(
                    title = "No batches yet",
                    description = "Tap Create New Batch above to publish your first one.",
                    actionLabel = "Create Batch",
                    onAction = onCreateBatchClick
                )
                else -> {
                    val groupedBatches = state.batches.groupBy { it.folder }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        groupedBatches.forEach { (folder, batches) ->
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (folder.isBlank()) "Uncategorized" else "Folder: $folder",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    if (folder.isNotBlank()) {
                                        TextButton(onClick = {
                                            folderRenameText = folder
                                            showEditFolderDialog = folder
                                        }) {
                                            Text(stringResource(R.string.ui_rename_folder))
                                        }
                                    }
                                }
                            }

                            items(batches, key = { it.batchId }) { batch ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(text = batch.title, style = MaterialTheme.typography.titleMedium)
                                        Text(text = "Exam: ${batch.examName}")
                                        Text(text = "Price: ${batch.price}")
                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            TextButton(onClick = { onAddSubjectClick(batch.batchId) }) {
                                                Text(stringResource(R.string.ui_subjects))
                                            }
                                            TextButton(onClick = { onCreateQuizClick(batch.batchId) }) {
                                                Text(stringResource(R.string.ui_manage_quizzes))
                                            }
                                            TextButton(onClick = { showAddQuizModal = batch.batchId }) {
                                                Text(stringResource(R.string.ui_add_quizzes))
                                            }
                                        }
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            androidx.compose.material3.IconButton(
                                                onClick = { viewModel.moveBatch(batch.batchId, true) },
                                                enabled = batches.indexOf(batch) > 0
                                            ) {
                                                androidx.compose.material3.Icon(
                                                    androidx.compose.material.icons.Icons.Default.ArrowUpward,
                                                    contentDescription = "Move Up"
                                                )
                                            }
                                            androidx.compose.material3.IconButton(
                                                onClick = { viewModel.moveBatch(batch.batchId, false) },
                                                enabled = batches.indexOf(batch) < batches.size - 1
                                            ) {
                                                androidx.compose.material3.Icon(
                                                    androidx.compose.material.icons.Icons.Default.ArrowDownward,
                                                    contentDescription = "Move Down"
                                                )
                                            }
                                            TextButton(onClick = {
                                                batchFolderText = batch.folder
                                                showBatchFolderDialog = batch
                                            }) {
                                                Text(stringResource(R.string.ui_folder))
                                            }
                                            TextButton(onClick = { onEditBatchClick(batch.batchId) }) {
                                                Text(stringResource(R.string.action_edit))
                                            }
                                            TextButton(onClick = { viewModel.delete(batch.batchId) }) {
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
    }

    if (showEditFolderDialog != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEditFolderDialog = null },
            title = { Text(stringResource(R.string.ui_rename_folder)) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = folderRenameText,
                    onValueChange = { folderRenameText = it },
                    label = { Text(stringResource(R.string.ui_folder_name)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameFolder(showEditFolderDialog!!, folderRenameText)
                    showEditFolderDialog = null
                }) {
                    Text(stringResource(R.string.ui_rename))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditFolderDialog = null }) {
                    Text(stringResource(R.string.quiz_cancel))
                }
            }
        )
    }

    if (showBatchFolderDialog != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showBatchFolderDialog = null },
            title = { Text(stringResource(R.string.ui_assign_folder)) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = batchFolderText,
                    onValueChange = { batchFolderText = it },
                    label = { Text(stringResource(R.string.ui_folder_name)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateBatchFolder(showBatchFolderDialog!!.batchId, batchFolderText)
                    showBatchFolderDialog = null
                }) {
                    Text(stringResource(R.string.ui_assign))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchFolderDialog = null }) {
                    Text(stringResource(R.string.quiz_cancel))
                }
            }
        )
    }

    if (showAddQuizModal != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showAddQuizModal = null }) {
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(400.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.ui_select_quizzes_to_add), style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(16.dp))

                    if (userTests.isEmpty()) {
                        Text(stringResource(R.string.ui_no_quizzes_found))
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(userTests, key = { it.testId }) { test ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedTestIds = if (selectedTestIds.contains(test.testId)) {
                                                selectedTestIds - test.testId
                                            } else {
                                                selectedTestIds + test.testId
                                            }
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    androidx.compose.material3.Checkbox(
                                        checked = selectedTestIds.contains(test.testId),
                                        onCheckedChange = null
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(test.title)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showAddQuizModal = null }) {
                            Text(stringResource(R.string.quiz_cancel))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                viewModel.addQuizzesToBatch(
                                    batchId = showAddQuizModal!!,
                                    testIds = selectedTestIds,
                                    creatorId = userId,
                                    onComplete = { showAddQuizModal = null }
                                )
                            },
                            enabled = selectedTestIds.isNotEmpty() && !isAddingQuizzes
                        ) {
                            Text(if (isAddingQuizzes) "Adding..." else "Add Selected")
                        }
                    }
                }
            }
        }
    }
}
