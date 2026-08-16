package com.studypur.quizx.creator.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.creator.questions.QuestionPrivate
import java.util.UUID

@Composable
fun QuestionBuilderForm(
    testId: String,
    initialPublic: Question? = null,
    initialPrivate: QuestionPrivate? = null,
    isSaving: Boolean,
    isEnhancing: Boolean,
    onSave: (Question, QuestionPrivate) -> Unit,
    onCancel: (() -> Unit)? = null,
    onEnhanceExplanation: (topic: String, questionText: String, currentExplanation: String, onEnhanced: (String) -> Unit) -> Unit
) {
    var questionType by remember { mutableStateOf(initialPublic?.type ?: "MULTIPLE_CHOICE") }
    var questionText by remember { mutableStateOf(initialPublic?.questionText ?: "") }
    var optionA by remember { mutableStateOf(initialPublic?.optionA ?: "") }
    var optionB by remember { mutableStateOf(initialPublic?.optionB ?: "") }
    var optionC by remember { mutableStateOf(initialPublic?.optionC ?: "") }
    var optionD by remember { mutableStateOf(initialPublic?.optionD ?: "") }
    var imageUrl by remember { mutableStateOf(initialPublic?.imageUrl ?: "") }
    var optionAImageUrl by remember { mutableStateOf(initialPublic?.optionAImageUrl ?: "") }
    var optionBImageUrl by remember { mutableStateOf(initialPublic?.optionBImageUrl ?: "") }
    var optionCImageUrl by remember { mutableStateOf(initialPublic?.optionCImageUrl ?: "") }
    var optionDImageUrl by remember { mutableStateOf(initialPublic?.optionDImageUrl ?: "") }
    
    var correctAnswer by remember { mutableStateOf(initialPrivate?.correctAnswer ?: "A") }
    var explanation by remember { mutableStateOf(initialPrivate?.explanation ?: "") }

    var section by remember { mutableStateOf(initialPublic?.section ?: "") }

    // For Match Type
    var matchPairs by remember { mutableStateOf(initialPublic?.matchPairs?.toMutableMap() ?: mutableMapOf()) }
    var newMatchLeft by remember { mutableStateOf("") }
    var newMatchRight by remember { mutableStateOf("") }

    // For Statements
    var statements by remember { mutableStateOf(initialPublic?.statements ?: listOf()) }
    var newStatement by remember { mutableStateOf("") }

    var topic by remember { mutableStateOf(initialPublic?.topic ?: "") }

    val questionTypes = listOf("MULTIPLE_CHOICE", "COLUMN_MATCH", "STATEMENT", "TRUE_FALSE")
    val templates = listOf("Select Template", "Math Equation", "Code Snippet", "History Fact")
    var selectedTemplate by remember { mutableStateOf(templates[0]) }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Only show template picker if it's a new question (no initialPublic)
                if (initialPublic == null) {
                    GroupedCategoryPicker(
                        selectedCategory = selectedTemplate,
                        onCategoryChanged = { tpl ->
                            selectedTemplate = tpl
                            when (tpl) {
                                "Math Equation" -> {
                                    questionType = "MULTIPLE_CHOICE"
                                    questionText = "Solve for x: \$\$2x + 5 = 15\$\$"
                                    optionA = "5"
                                    optionB = "10"
                                    optionC = "2.5"
                                    optionD = "15"
                                    correctAnswer = "A"
                                    explanation = "Subtract 5 from both sides to get 2x = 10. Divide by 2 to get x = 5."
                                }
                                "Code Snippet" -> {
                                    questionType = "MULTIPLE_CHOICE"
                                    questionText = "What will be the output of the following Kotlin code?\n\n```kotlin\nval x = listOf(1, 2, 3)\nprint(x.map { it * 2 })\n```"
                                    optionA = "[1, 2, 3]"
                                    optionB = "[2, 4, 6]"
                                    optionC = "Error"
                                    optionD = "None of the above"
                                    correctAnswer = "B"
                                    explanation = "The map function multiplies each element by 2."
                                }
                                "History Fact" -> {
                                    questionType = "MULTIPLE_CHOICE"
                                    questionText = "In which year did India gain independence?"
                                    optionA = "1945"
                                    optionB = "1947"
                                    optionC = "1950"
                                    optionD = "1942"
                                    correctAnswer = "B"
                                    explanation = "India gained independence on August 15, 1947."
                                }
                            }
                        },
                        categories = templates,
                        label = "Load Question Template"
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                GroupedCategoryPicker(
                    selectedCategory = questionType,
                    onCategoryChanged = {
                        questionType = it
                        if (it == "TRUE_FALSE") {
                            optionA = "True"
                            optionB = "False"
                            optionC = ""
                            optionD = ""
                        }
                    },
                    categories = questionTypes,
                    label = "Question Type"
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(value = section, onValueChange = { section = it }, label = { Text("Section (Optional)") }, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(value = questionText, onValueChange = { questionText = it }, label = { Text("Question Text (Supports **bold**, [img=url], \$\$math\$\$)") }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = imageUrl, onValueChange = { imageUrl = it }, label = { Text("Question Image URL (Optional)") }, modifier = Modifier.weight(1f))
                    ImageUploadButton(testId = testId, onImageUploaded = { imageUrl = it })
                    if (imageUrl.isNotBlank()) {
                        IconButton(onClick = { imageUrl = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear Image") }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                when (questionType) {
                    "COLUMN_MATCH" -> {
                        Text("Match Pairs:", style = MaterialTheme.typography.titleSmall)
                        matchPairs.forEach { (k, v) ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("$k -> $v", modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    matchPairs = matchPairs.toMutableMap().apply { remove(k) }
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove")
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = newMatchLeft, onValueChange = { newMatchLeft = it }, label = { Text("Column A") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = newMatchRight, onValueChange = { newMatchRight = it }, label = { Text("Column B") }, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                if (newMatchLeft.isNotBlank() && newMatchRight.isNotBlank()) {
                                    matchPairs = matchPairs.toMutableMap().apply { put(newMatchLeft, newMatchRight) }
                                    newMatchLeft = ""
                                    newMatchRight = ""
                                }
                            }) { Icon(Icons.Default.Add, contentDescription = "Add") }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    "STATEMENT" -> {
                        Text("Statements:", style = MaterialTheme.typography.titleSmall)
                        statements.forEachIndexed { i, s ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${i+1}. $s", modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    statements = statements.toMutableList().apply { removeAt(i) }
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove")
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = newStatement, onValueChange = { newStatement = it }, label = { Text("New Statement") }, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                if (newStatement.isNotBlank()) {
                                    statements = statements.toMutableList().apply { add(newStatement) }
                                    newStatement = ""
                                }
                            }) { Icon(Icons.Default.Add, contentDescription = "Add") }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                if (questionType == "MULTIPLE_CHOICE" || questionType == "TRUE_FALSE") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedTextField(value = optionA, onValueChange = { optionA = it }, label = { Text("Option A") }, modifier = Modifier.fillMaxWidth(), readOnly = questionType == "TRUE_FALSE")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = optionAImageUrl, onValueChange = { optionAImageUrl = it }, label = { Text("Option A Image URL") }, modifier = Modifier.weight(1f))
                                ImageUploadButton(testId = testId, onImageUploaded = { optionAImageUrl = it })
                                if (optionAImageUrl.isNotBlank()) IconButton(onClick = { optionAImageUrl = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedTextField(value = optionB, onValueChange = { optionB = it }, label = { Text("Option B") }, modifier = Modifier.fillMaxWidth(), readOnly = questionType == "TRUE_FALSE")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = optionBImageUrl, onValueChange = { optionBImageUrl = it }, label = { Text("Option B Image URL") }, modifier = Modifier.weight(1f))
                                ImageUploadButton(testId = testId, onImageUploaded = { optionBImageUrl = it })
                                if (optionBImageUrl.isNotBlank()) IconButton(onClick = { optionBImageUrl = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (questionType == "MULTIPLE_CHOICE") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                OutlinedTextField(value = optionC, onValueChange = { optionC = it }, label = { Text("Option C") }, modifier = Modifier.fillMaxWidth())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(value = optionCImageUrl, onValueChange = { optionCImageUrl = it }, label = { Text("Option C Image URL") }, modifier = Modifier.weight(1f))
                                    ImageUploadButton(testId = testId, onImageUploaded = { optionCImageUrl = it })
                                    if (optionCImageUrl.isNotBlank()) IconButton(onClick = { optionCImageUrl = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                OutlinedTextField(value = optionD, onValueChange = { optionD = it }, label = { Text("Option D") }, modifier = Modifier.fillMaxWidth())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(value = optionDImageUrl, onValueChange = { optionDImageUrl = it }, label = { Text("Option D Image URL") }, modifier = Modifier.weight(1f))
                                    ImageUploadButton(testId = testId, onImageUploaded = { optionDImageUrl = it })
                                    if (optionDImageUrl.isNotBlank()) IconButton(onClick = { optionDImageUrl = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(value = correctAnswer, onValueChange = { correctAnswer = it }, label = { Text("Correct Answer ${if (questionType == "MULTIPLE_CHOICE" || questionType == "TRUE_FALSE") "(A/B/C/D)" else ""}") }, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = explanation, onValueChange = { explanation = it }, label = { Text("Explanation (Optional)") }, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (questionText.isNotBlank()) {
                                onEnhanceExplanation(topic, questionText, explanation) { enhanced ->
                                    explanation = enhanced
                                }
                            }
                        },
                        enabled = !isEnhancing && questionText.isNotBlank()
                    ) {
                        Text(if (isEnhancing) "Enhancing..." else "AI Enhance")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(value = topic, onValueChange = { topic = it }, label = { Text("Topic Tag (For Analysis)") }, modifier = Modifier.fillMaxWidth())
            }
        }

        if (questionText.isNotBlank() || imageUrl.isNotBlank()) {
            Spacer(modifier = Modifier.height(16.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Live Preview:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(4.dp))
                    if (imageUrl.isNotBlank()) {
                        RichTextDisplay(text = "[img=$imageUrl]")
                    }
                    RichTextDisplay(text = questionText)
                    Spacer(modifier = Modifier.height(8.dp))
                    if (questionType == "MULTIPLE_CHOICE" || questionType == "TRUE_FALSE") {
                        if (optionA.isNotBlank() || optionAImageUrl.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("A. ", style = MaterialTheme.typography.bodyMedium)
                                if (optionAImageUrl.isNotBlank()) RichTextDisplay(text = "[img=$optionAImageUrl]")
                                RichTextDisplay(text = optionA)
                            }
                        }
                        if (optionB.isNotBlank() || optionBImageUrl.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("B. ", style = MaterialTheme.typography.bodyMedium)
                                if (optionBImageUrl.isNotBlank()) RichTextDisplay(text = "[img=$optionBImageUrl]")
                                RichTextDisplay(text = optionB)
                            }
                        }
                        if (optionC.isNotBlank() || optionCImageUrl.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("C. ", style = MaterialTheme.typography.bodyMedium)
                                if (optionCImageUrl.isNotBlank()) RichTextDisplay(text = "[img=$optionCImageUrl]")
                                RichTextDisplay(text = optionC)
                            }
                        }
                        if (optionD.isNotBlank() || optionDImageUrl.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("D. ", style = MaterialTheme.typography.bodyMedium)
                                if (optionDImageUrl.isNotBlank()) RichTextDisplay(text = "[img=$optionDImageUrl]")
                                RichTextDisplay(text = optionD)
                            }
                        }
                    }
                    if (questionType == "COLUMN_MATCH") {
                        matchPairs.forEach { (k, v) ->
                            Text("• $k -> $v", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (questionType == "STATEMENT") {
                        statements.forEachIndexed { i, s ->
                            Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onCancel != null) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Cancel", modifier = Modifier.padding(vertical = 8.dp))
                }
            }

            Button(
                onClick = {
                    // For new questions, assign a UUID. For existing ones, keep ID.
                    val targetQuestionId = initialPublic?.questionId ?: UUID.randomUUID().toString()
                    val targetTestId = initialPublic?.testId ?: ""

                    val publicQ = initialPublic?.copy(
                        questionText = questionText,
                        optionA = optionA,
                        optionB = optionB,
                        optionC = optionC,
                        optionD = optionD,
                        imageUrl = imageUrl,
                        optionAImageUrl = optionAImageUrl,
                        optionBImageUrl = optionBImageUrl,
                        optionCImageUrl = optionCImageUrl,
                        optionDImageUrl = optionDImageUrl,
                        topic = topic,
                        type = questionType,
                        matchPairs = matchPairs,
                        statements = statements,
                        section = section
                    ) ?: Question(
                        questionId = targetQuestionId,
                        testId = targetTestId,
                        questionText = questionText,
                        optionA = optionA,
                        optionB = optionB,
                        optionC = optionC,
                        optionD = optionD,
                        imageUrl = imageUrl,
                        optionAImageUrl = optionAImageUrl,
                        optionBImageUrl = optionBImageUrl,
                        optionCImageUrl = optionCImageUrl,
                        optionDImageUrl = optionDImageUrl,
                        topic = topic,
                        type = questionType,
                        matchPairs = matchPairs,
                        statements = statements,
                        section = section
                    )

                    val privateQ = initialPrivate?.copy(
                        correctAnswer = correctAnswer.uppercase(),
                        explanation = explanation,
                        type = questionType,
                        section = section
                    ) ?: QuestionPrivate(
                        questionId = targetQuestionId,
                        testId = targetTestId,
                        correctAnswer = correctAnswer.uppercase(),
                        explanation = explanation,
                        type = questionType,
                        section = section
                    )

                    onSave(publicQ, privateQ)
                },
                enabled = !isSaving && questionText.isNotBlank() && optionA.isNotBlank() && optionB.isNotBlank() && correctAnswer.isNotBlank(),
                modifier = Modifier.weight(2f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(if (isSaving) "Saving..." else "Save Question", modifier = Modifier.padding(vertical = 8.dp))
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}
