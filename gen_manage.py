new_content = """package com.studypur.quizx.creator.questions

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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.creator.components.RichTextDisplay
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
            Text("Manage Questions", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onAddQuestionsClick) { Text("Add") }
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
                    DropdownMenuItem(text = { Text("All Sections") }, onClick = { viewModel.setSectionFilter(null); sectionExpanded = false })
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
                    DropdownMenuItem(text = { Text("All Types") }, onClick = { viewModel.setTypeFilter(null); typeExpanded = false })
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
                    OutlinedButton(onClick = { viewModel.clearSelection() }) { Text("Clear") }
                    Button(onClick = { bulkMoveDialog = true }) { Text("Move") }
                    Button(
                        onClick = {
                            viewModel.bulkDelete(
                                onComplete = { showMessage("Deleted ${selectedIds.size} questions") },
                                onError = { showMessage("Bulk delete failed: ${it.message}") }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text("Delete") }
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
            title = { Text("Move Selected Questions") },
            text = {
                Column {
                    Text("Enter target section name:")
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
                }) { Text("Move") }
            },
            dismissButton = {
                TextButton(onClick = { bulkMoveDialog = false }) { Text("Cancel") }
            }
        )
    }

    deletingQuestion?.let { q ->
        AlertDialog(
            onDismissRequest = { deletingQuestion = null },
            title = { Text("Delete this question?") },
            text = { Text("Both the public question and its answer key will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    val qid = q.questionId
                    deletingQuestion = null
                    viewModel.delete(qid) { e ->
                        showMessage("Delete failed: ${e.message ?: "unknown error"}")
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingQuestion = null }) { Text("Cancel") }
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
    var text by remember { mutableStateOf(question.questionText) }
    var optA by remember { mutableStateOf(question.optionA) }
    var optB by remember { mutableStateOf(question.optionB) }
    var optC by remember { mutableStateOf(question.optionC) }
    var optD by remember { mutableStateOf(question.optionD) }
    var section by remember { mutableStateOf(question.section) }
    var type by remember { mutableStateOf(question.type) }

    var correctAnswer by remember { mutableStateOf(privateQuestion?.correctAnswer ?: "") }
    var explanation by remember { mutableStateOf(privateQuestion?.explanation ?: "") }

    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Question") },
        text = {
            Column(modifier = Modifier.verticalScroll(scrollState).fillMaxWidth()) {
                OutlinedTextField(
                    value = section,
                    onValueChange = { section = it },
                    label = { Text("Section") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = type,
                    onValueChange = { type = it },
                    label = { Text("Type (MULTIPLE_CHOICE, TRUE_FALSE, etc.)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Question Text") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
                Spacer(Modifier.height(8.dp))

                if (type == "MULTIPLE_CHOICE" || type == "TRUE_FALSE" || type == "STATEMENT") {
                    OutlinedTextField(value = optA, onValueChange = { optA = it }, label = { Text("Option A") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = optB, onValueChange = { optB = it }, label = { Text("Option B") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = optC, onValueChange = { optC = it }, label = { Text("Option C") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = optD, onValueChange = { optD = it }, label = { Text("Option D") }, modifier = Modifier.fillMaxWidth())
                }

                Spacer(Modifier.height(16.dp))
                Text("Answer Key", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = correctAnswer,
                    onValueChange = { correctAnswer = it },
                    label = { Text("Correct Answer (A, B, C, D)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = explanation,
                    onValueChange = { explanation = it },
                    label = { Text("Explanation") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val updatedPublic = question.copy(
                    questionText = text,
                    optionA = optA,
                    optionB = optB,
                    optionC = optC,
                    optionD = optD,
                    section = section,
                    type = type
                )
                val updatedPrivate = privateQuestion?.copy(
                    correctAnswer = correctAnswer,
                    explanation = explanation,
                    section = section,
                    type = type
                )
                onSave(updatedPublic, updatedPrivate)
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
"""

with open('feature/creator/src/main/java/com/studypur/quizx/creator/questions/ManageQuestions.kt', 'w') as f:
    f.write(new_content)
