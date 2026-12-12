package com.studypur.quizx.creator.questions

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.creator.components.RichTextDisplay
import com.studypur.quizx.creator.components.QuestionBuilderForm
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageQuestions(
    testId: String,
    onAddQuestionsClick: () -> Unit,
    viewModel: ManageQuestionsViewModel = hiltViewModel()
) {
    val showMessage = AppMessage.show()
    LaunchedEffect(testId) { viewModel.load(testId) }
    val state by viewModel.state.collectAsState()

    val questions = state.questions
    val privateQuestions = state.privateQuestions
    val isLoading = state.isLoading
    val loadError = state.error
    val workingOn = state.workingOn
    val selectedIds = state.selectedQuestionIds
    val selectedSection = state.selectedSection
    val selectedType = state.selectedType

    var deletingQuestion by remember { mutableStateOf<Question?>(null) }
    var editingQuestion by remember { mutableStateOf<Question?>(null) }
    var bulkMoveDialog by remember { mutableStateOf(false) }

    // Filter questions
    val filteredQuestions = questions.filter { q ->
        (selectedSection == null || q.section == selectedSection) &&
        (selectedType == null || q.type == selectedType)
    }.sortedBy { it.orderIndex }

    val allSections = questions.map { it.section }.filter { it.isNotBlank() }.distinct()
    val allTypes = questions.map { it.type }.distinct()

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.ui_manage_questions), style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onAddQuestionsClick) { Text(stringResource(R.string.ui_add)) }
        }

        // Filters
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            var sectionExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = sectionExpanded,
                onExpandedChange = { sectionExpanded = !sectionExpanded },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = selectedSection ?: "All Sections",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sectionExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = sectionExpanded,
                    onDismissRequest = { sectionExpanded = false }
                ) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.ui_all_sections)) }, onClick = { viewModel.setSectionFilter(null); sectionExpanded = false })
                    allSections.forEach { sec ->
                        DropdownMenuItem(text = { Text(sec) }, onClick = { viewModel.setSectionFilter(sec); sectionExpanded = false })
                    }
                }
            }

            var typeExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = typeExpanded,
                onExpandedChange = { typeExpanded = !typeExpanded },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = selectedType ?: "All Types",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = typeExpanded,
                    onDismissRequest = { typeExpanded = false }
                ) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.ui_all_types)) }, onClick = { viewModel.setTypeFilter(null); typeExpanded = false })
                    allTypes.forEach { t ->
                        DropdownMenuItem(text = { Text(t) }, onClick = { viewModel.setTypeFilter(t); typeExpanded = false })
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Bulk Actions Bar
        if (selectedIds.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${selectedIds.size} selected", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.clearSelection() }) { Text(stringResource(R.string.quiz_clear)) }
                    Button(onClick = { bulkMoveDialog = true }) { Text(stringResource(R.string.ui_move)) }
                    Button(
                        onClick = {
                            viewModel.bulkDelete(
                                onComplete = { showMessage("Deleted ${selectedIds.size} questions") },
                                onError = { showMessage("Bulk delete failed: ${it.message}") }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text(stringResource(R.string.action_delete)) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        when {
            isLoading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) { LoadingState() }

            loadError != null -> ErrorState(
                title = "Couldn't load questions",
                description = loadError?.message,
                onRetry = { viewModel.load(testId) }
            )

            questions.isEmpty() -> EmptyState(
                title = "No questions yet",
                description = "Add questions manually, paste raw text, or upload a ZIP.",
                actionLabel = "Add questions",
                onAction = onAddQuestionsClick
            )

            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(filteredQuestions, key = { _, q -> q.questionId }) { index, q ->
                    QuestionCard(
                        q = q,
                        isSelected = selectedIds.contains(q.questionId),
                        isWorking = workingOn == q.questionId,
                        onToggleSelect = { viewModel.toggleSelection(q.questionId) },
                        onEdit = { editingQuestion = q },
                        onDelete = { deletingQuestion = q },
                        onMoveUp = if (index > 0) {
                            { viewModel.moveQuestion(q.questionId, true) }
                        } else null,
                        onMoveDown = if (index < filteredQuestions.size - 1) {
                            { viewModel.moveQuestion(q.questionId, false) }
                        } else null
                    )
                }
            }
        }
    }

    if (bulkMoveDialog) {
        var targetSection by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { bulkMoveDialog = false },
            title = { Text(stringResource(R.string.ui_move_selected_questions)) },
            text = {
                Column {
                    Text(stringResource(R.string.ui_enter_target_section_name))
                    OutlinedTextField(
                        value = targetSection,
                        onValueChange = { targetSection = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (targetSection.isNotBlank()) {
                        viewModel.bulkMoveToSection(
                            newSection = targetSection,
                            onComplete = {
                                showMessage("Moved ${selectedIds.size} questions to $targetSection")
                                bulkMoveDialog = false
                            },
                            onError = { showMessage("Bulk move failed: ${it.message}") }
                        )
                    }
                }) { Text(stringResource(R.string.ui_move)) }
            },
            dismissButton = {
                TextButton(onClick = { bulkMoveDialog = false }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }

    deletingQuestion?.let { q ->
        AlertDialog(
            onDismissRequest = { deletingQuestion = null },
            title = { Text(stringResource(R.string.ui_delete_this_question_confirm)) },
            text = { Text(stringResource(R.string.ui_both_the_public_question_and_its_answer_key_will_be)) },
            confirmButton = {
                TextButton(onClick = {
                    val qid = q.questionId
                    deletingQuestion = null
                    viewModel.delete(qid) { e ->
                        showMessage("Delete failed: ${e.message ?: "unknown error"}")
                    }
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingQuestion = null }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }

    editingQuestion?.let { q ->
        val privateQ = privateQuestions[q.questionId]
        EditQuestionDialog(
            question = q,
            privateQuestion = privateQ,
            onDismiss = { editingQuestion = null },
            onSave = { updatedPublic, updatedPrivate ->
                editingQuestion = null
                viewModel.updateQuestion(
                    updatedPublic,
                    updatedPrivate,
                    onComplete = { showMessage("Question updated") },
                    onError = { showMessage("Update failed: ${it.message}") }
                )
            }
        )
    }
}

@Composable
fun QuestionCard(
    q: Question,
    isSelected: Boolean,
    isWorking: Boolean,
    onToggleSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() }
            )
            Column(modifier = Modifier.weight(1f).padding(8.dp)) {
                if (q.section.isNotBlank()) {
                    Text(text = "Section: ${q.section}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                }
                RichTextDisplay(text = q.questionText)
                Spacer(Modifier.height(8.dp))

                when (q.type) {
                    "COLUMN_MATCH" -> {
                        q.matchPairs.forEach { (k, v) ->
                            Text("• $k -> $v", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    "STATEMENT" -> {
                        q.statements.forEachIndexed { i, s ->
                            Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        if (q.optionA.isNotBlank()) Text("A. ${q.optionA}")
                        if (q.optionB.isNotBlank()) Text("B. ${q.optionB}")
                        if (q.optionC.isNotBlank()) Text("C. ${q.optionC}")
                        if (q.optionD.isNotBlank()) Text("D. ${q.optionD}")
                    }
                    else -> { // MULTIPLE_CHOICE or TRUE_FALSE
                        if (q.optionA.isNotBlank()) Text("A. ${q.optionA}")
                        if (q.optionB.isNotBlank()) Text("B. ${q.optionB}")
                        if (q.optionC.isNotBlank()) Text("C. ${q.optionC}")
                        if (q.optionD.isNotBlank()) Text("D. ${q.optionD}")
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        if (q.topic.isNotBlank()) {
                            Text(
                                text = q.topic,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "+${q.marks}  /  -${q.negativeMarks} | Type: ${q.type}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = { onMoveUp?.invoke() }, enabled = onMoveUp != null) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up")
                }
                IconButton(onClick = { onMoveDown?.invoke() }, enabled = onMoveDown != null) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down")
                }
                IconButton(onClick = onEdit, enabled = !isWorking) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit")
                }
                IconButton(onClick = onDelete, enabled = !isWorking) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun EditQuestionDialog(
    question: Question,
    privateQuestion: QuestionPrivate?,
    onDismiss: () -> Unit,
    onSave: (Question, QuestionPrivate?) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top app bar for the edit screen
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.ui_edit_question), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                
                Box(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    QuestionBuilderForm(
                        testId = question.testId,
                        initialPublic = question,
                        initialPrivate = privateQuestion,
                        isSaving = false, // VM handles the loading state via workingOn, so we keep this false to avoid blocking the dialog immediately
                        isEnhancing = false, // Edit screen does not have VM connected for enhancing yet, but form supports it
                        onSave = { updatedPublic, updatedPrivate ->
                            onSave(updatedPublic, updatedPrivate)
                        },
                        onCancel = onDismiss,
                        onEnhanceExplanation = { _, _, _, _ ->
                            // Optional: Connect to ViewModel if we want AI enhance in Edit
                        }
                    )
                }
            }
        }
    }
}
