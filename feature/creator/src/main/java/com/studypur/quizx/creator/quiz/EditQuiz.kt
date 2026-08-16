package com.studypur.quizx.creator.quiz

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.creator.components.GroupedCategoryPicker
import com.studypur.quizx.creator.components.TargetExamTagPicker
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun EditQuiz(
    testId: String,
    onTestUpdated: () -> Unit,
    loadVm: EditQuizViewModel = hiltViewModel(),
    saveVm: CreateQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    LaunchedEffect(testId) { loadVm.load(testId) }
    val loadState by loadVm.state.collectAsState()
    val saveState by saveVm.state.collectAsState()

    when {
        loadState.isLoading -> LoadingState()
        loadState.loadError != null -> ErrorState(
            title = "Couldn't load test",
            description = loadState.loadError?.message,
            onRetry = { loadVm.load(testId) }
        )
        loadState.test == null -> EmptyState(
            title = "Test not found",
            description = "This test may have been removed."
        )
        else -> {
            // Capture into a local val so smart-cast removes the
            // `!!` — property re-reads on `loadState.test` aren't
            // smart-cast-eligible inside this branch.
            val test = requireNotNull(loadState.test)
            EditQuizForm(
                test = test,
                isSaving = saveState.isSaving,
                onSave = { title, desc, st, exam, dur, totalQ, totalM, negM, paid, price, disc, targetExams, isDemo ->
                    val userId = GetSession.getUserId(context) ?: return@EditQuizForm
                    saveVm.submit(
                        creatorId = userId,
                        existingTestId = testId,
                        batchIds = listOf(test.batchId),
                        title = title,
                        description = desc,
                        stateField = st,
                        examName = exam,
                        duration = dur,
                        totalQuestions = totalQ,
                        totalMarks = totalM,
                        negativeMarking = negM,
                        isPaid = paid,
                        price = price,
                        discountedPrice = disc,
                        medium = test.medium,
                        baseLanguage = test.baseLanguage,
                        targetExams = targetExams,
                        isDemo = isDemo,
                        onSaved = onTestUpdated,
                        onError = { e -> showMessage("Save failed: ${e.message ?: "unknown error"}") }
                    )
                }
            )
        }
    }
}

@Composable
private fun EditQuizForm(
    test: TestModel,
    isSaving: Boolean,
    onSave: (
        title: String,
        description: String,
        state: String,
        examName: String,
        duration: Int,
        totalQuestions: Int,
        totalMarks: Double,
        negativeMarking: Double,
        isPaid: Boolean,
        price: Double,
        discountedPrice: Double,
        targetExams: List<String>,
        isDemo: Boolean
    ) -> Unit
) {
    var title by remember { mutableStateOf(test.title) }
    var description by remember { mutableStateOf(test.description) }
    var state by remember { mutableStateOf(test.state) }
    var examName by remember { mutableStateOf(test.examName) }
    var targetExams by remember { mutableStateOf(test.targetExams) }
    var durationStr by remember { mutableStateOf(test.duration.toString()) }
    var totalQuestionsStr by remember { mutableStateOf(test.totalQuestions.toString()) }
    var totalMarksStr by remember {
        mutableStateOf(if (test.totalMarks == 0.0) "" else test.totalMarks.toString())
    }
    var negativeMarkingStr by remember {
        mutableStateOf(if (test.negativeMarking == 0.0) "" else test.negativeMarking.toString())
    }
    var isPaid by remember { mutableStateOf(test.isPaid) }
    var isDemo by remember { mutableStateOf(test.isDemo) }
    var priceStr by remember {
        mutableStateOf(if (test.price == 0.0) "" else test.price.toString())
    }
    var discountedPriceStr by remember {
        mutableStateOf(if (test.discountedPrice == 0.0) "" else test.discountedPrice.toString())
    }

    val stateCategories = listOf("Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh", "Goa", "Gujarat", "Haryana", "Himachal Pradesh", "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur", "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal", "Delhi", "Jammu and Kashmir", "National")
    val examCategories = listOf("SSC", "UPSC", "Banking", "Railway", "Defense", "State PSC", "Teaching", "Engineering", "Medical", "Law", "Management", "School", "Other")

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Test Title") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GroupedCategoryPicker(
            selectedCategory = state,
            onCategoryChanged = { state = it },
            categories = stateCategories,
            label = "State"
        )
        Spacer(Modifier.height(8.dp))
        GroupedCategoryPicker(
            selectedCategory = examName,
            onCategoryChanged = { examName = it },
            categories = examCategories,
            label = "Exam Category"
        )
        Spacer(Modifier.height(8.dp))
        TargetExamTagPicker(
            selectedExams = targetExams,
            onExamsChanged = { targetExams = it }
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = durationStr, onValueChange = { durationStr = it }, label = { Text("Duration (minutes)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = totalQuestionsStr, onValueChange = { totalQuestionsStr = it }, label = { Text("Total Questions") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = totalMarksStr, onValueChange = { totalMarksStr = it }, label = { Text("Total Marks") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = negativeMarkingStr, onValueChange = { negativeMarkingStr = it }, label = { Text("Negative Marking") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
                Text("Is Paid Test?")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isDemo, onCheckedChange = { isDemo = it })
                Text("Is Demo Test?")
            }
        }
        if (isPaid) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = priceStr, onValueChange = { priceStr = it }, label = { Text("Price (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = discountedPriceStr, onValueChange = { discountedPriceStr = it }, label = { Text("Discounted Price (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = {
                onSave(
                    title,
                    description,
                    state,
                    examName,
                    durationStr.toIntOrNull() ?: 0,
                    totalQuestionsStr.toIntOrNull() ?: 0,
                    totalMarksStr.toDoubleOrNull() ?: 0.0,
                    negativeMarkingStr.toDoubleOrNull() ?: 0.0,
                    isPaid,
                    priceStr.toDoubleOrNull() ?: 0.0,
                    discountedPriceStr.toDoubleOrNull() ?: 0.0,
                    targetExams,
                    isDemo
                )
            },
            enabled = !isSaving && title.isNotBlank() && durationStr.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSaving) "Saving..." else "Save changes")
        }
    }
}
