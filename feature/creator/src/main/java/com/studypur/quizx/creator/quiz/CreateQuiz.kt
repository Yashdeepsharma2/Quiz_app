package com.studypur.quizx.creator.quiz

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.AppMessage

@Composable
fun CreateQuiz(
    batchId: String,
    onTestCreated: () -> Unit,
    viewModel: CreateQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val vmState by viewModel.state.collectAsState()

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    var examName by remember { mutableStateOf("") }
    var durationStr by remember { mutableStateOf("") }
    var totalQuestionsStr by remember { mutableStateOf("") }
    var totalMarksStr by remember { mutableStateOf("") }
    var negativeMarkingStr by remember { mutableStateOf("") }
    var priceStr by remember { mutableStateOf("") }
    var discountedPriceStr by remember { mutableStateOf("") }
    var isPaid by remember { mutableStateOf(false) }
    var selectedMedium by remember { mutableStateOf("English") }
    var selectedBaseLanguage by remember { mutableStateOf("English") }
    val isSaving = vmState.isSaving

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Test Title") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text("State") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = examName, onValueChange = { examName = it }, label = { Text("Exam Name") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = durationStr, onValueChange = { durationStr = it }, label = { Text("Duration (minutes)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = totalQuestionsStr, onValueChange = { totalQuestionsStr = it }, label = { Text("Total Questions") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = totalMarksStr, onValueChange = { totalMarksStr = it }, label = { Text("Total Marks") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = negativeMarkingStr, onValueChange = { negativeMarkingStr = it }, label = { Text("Negative Marking (e.g. 0.25)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(16.dp))

        Text("Medium", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.Start))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val mediums = listOf("English", "Hindi", "Bilingual")
            mediums.forEach { med ->
                FilterChip(
                    selected = selectedMedium == med,
                    onClick = { selectedMedium = med },
                    label = { Text(med) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text("Base Language", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.Start))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val languages = listOf("English", "Hindi")
            languages.forEach { lang ->
                FilterChip(
                    selected = selectedBaseLanguage == lang,
                    onClick = { selectedBaseLanguage = lang },
                    label = { Text(lang) }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
            Text("Is Paid Test?")
        }

        if (isPaid) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = priceStr, onValueChange = { priceStr = it }, label = { Text("Price (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = discountedPriceStr, onValueChange = { discountedPriceStr = it }, label = { Text("Discounted Price (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                val userId = GetSession.getUserId(context) ?: return@Button
                viewModel.submit(
                    creatorId = userId,
                    existingTestId = null,
                    batchId = batchId,
                    title = title,
                    description = description,
                    stateField = state,
                    examName = examName,
                    duration = durationStr.toIntOrNull() ?: 0,
                    totalQuestions = totalQuestionsStr.toIntOrNull() ?: 0,
                    totalMarks = totalMarksStr.toDoubleOrNull() ?: 0.0,
                    negativeMarking = negativeMarkingStr.toDoubleOrNull() ?: 0.0,
                    isPaid = isPaid,
                    price = priceStr.toDoubleOrNull() ?: 0.0,
                    discountedPrice = discountedPriceStr.toDoubleOrNull() ?: 0.0,
                    medium = selectedMedium,
                    baseLanguage = selectedBaseLanguage,
                    onSaved = onTestCreated,
                    onError = { e -> showMessage("Save failed: ${e.message ?: "unknown error"}") }
                )
            },
            enabled = !isSaving && title.isNotBlank() && durationStr.isNotBlank() && (!isPaid || priceStr.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSaving) "Saving..." else "Create Test")
        }
    }
}
