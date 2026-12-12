package com.studypur.quizx.creator.quiz

import com.studypur.quizx.creator.components.ThumbnailPicker
import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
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
import com.studypur.quizx.creator.components.GroupedCategoryPicker
import com.studypur.quizx.creator.components.TargetExamTagPicker
import com.studypur.quizx.ui.state.AppMessage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateQuiz(
    batchId: String,
    onTestCreated: () -> Unit,
    viewModel: CreateQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val vmState by viewModel.state.collectAsState()
    val userId = GetSession.getUserId(context)

    LaunchedEffect(userId) {
        if (userId != null) {
            viewModel.loadBatches(userId)
        }
    }

    var thumbnailUrl by remember { mutableStateOf("") }
    var uploadingCover by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    var examName by remember { mutableStateOf("") }
    var targetExams by remember { mutableStateOf(emptyList<String>()) }
    var durationStr by remember { mutableStateOf("") }
    var totalQuestionsStr by remember { mutableStateOf("") }
    var totalMarksStr by remember { mutableStateOf("") }
    var negativeMarkingStr by remember { mutableStateOf("") }
    var priceStr by remember { mutableStateOf("") }
    var discountedPriceStr by remember { mutableStateOf("") }
    var isPaid by remember { mutableStateOf(false) }
    var isDemo by remember { mutableStateOf(false) }
    var selectedMedium by remember { mutableStateOf("English") }
    var selectedBaseLanguage by remember { mutableStateOf("English") }
    // Multi-batch selection: start with the navigated-to batchId
    var selectedBatchIds by remember { mutableStateOf(setOf(batchId)) }
    val isSaving = vmState.isSaving

    val stateCategories = listOf("Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh", "Goa", "Gujarat", "Haryana", "Himachal Pradesh", "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur", "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal", "Delhi", "Jammu and Kashmir", "National")
    val examCategories = listOf("SSC", "UPSC", "Banking", "Railway", "Defense", "State PSC", "Teaching", "Engineering", "Medical", "Law", "Management", "School", "Other")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Multi-batch picker (chip-based)
        if (!vmState.isLoadingBatches && vmState.availableBatches.isNotEmpty()) {
            Text(
                "Place in Batches",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.Start)
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                vmState.availableBatches.forEach { batch ->
                    FilterChip(
                        selected = selectedBatchIds.contains(batch.batchId),
                        onClick = {
                            selectedBatchIds = if (selectedBatchIds.contains(batch.batchId)) {
                                // Don't allow deselecting the last batch
                                if (selectedBatchIds.size > 1) selectedBatchIds - batch.batchId
                                else selectedBatchIds
                            } else {
                                selectedBatchIds + batch.batchId
                            }
                        },
                        label = { Text(batch.title) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        ThumbnailPicker("quizThumbnail", thumbnailUrl, { uploadingCover = it }) { thumbnailUrl = it }
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(stringResource(R.string.ui_test_title)) }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(stringResource(R.string.ui_description)) }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        GroupedCategoryPicker(
            selectedCategory = state,
            onCategoryChanged = { state = it },
            categories = stateCategories,
            label = "State"
        )
        Spacer(modifier = Modifier.height(8.dp))
        GroupedCategoryPicker(
            selectedCategory = examName,
            onCategoryChanged = { examName = it },
            categories = examCategories,
            label = "Exam Category"
        )
        Spacer(modifier = Modifier.height(8.dp))
        TargetExamTagPicker(
            selectedExams = targetExams,
            onExamsChanged = { targetExams = it }
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = durationStr, onValueChange = { durationStr = it }, label = { Text(stringResource(R.string.ui_duration_minutes)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = totalQuestionsStr, onValueChange = { totalQuestionsStr = it }, label = { Text(stringResource(R.string.ui_total_questions)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = totalMarksStr, onValueChange = { totalMarksStr = it }, label = { Text(stringResource(R.string.ui_total_marks)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = negativeMarkingStr, onValueChange = { negativeMarkingStr = it }, label = { Text(stringResource(R.string.ui_negative_marking_e_g_0_25)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(16.dp))

        Text(stringResource(R.string.ui_medium), style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.Start))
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

        Text(stringResource(R.string.ui_base_language), style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.Start))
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

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
                Text(stringResource(R.string.ui_is_paid_test_confirm))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isDemo, onCheckedChange = { isDemo = it })
                Text(stringResource(R.string.ui_is_demo_test_confirm))
            }
        }

        if (isPaid) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = priceStr, onValueChange = { priceStr = it }, label = { Text(stringResource(R.string.ui_price_inr)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = discountedPriceStr, onValueChange = { discountedPriceStr = it }, label = { Text(stringResource(R.string.ui_discounted_price_inr)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
        }

        if (selectedBatchIds.size > 1) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Quiz will be placed in ${selectedBatchIds.size} batches (independent copies)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                val currentUserId = GetSession.getUserId(context) ?: return@Button
                viewModel.submit(
                    creatorId = currentUserId,
                    existingTestId = null,
                    batchIds = selectedBatchIds.toList(),
                    title = title,
                    thumbnailUrl = thumbnailUrl,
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
                    targetExams = targetExams,
                    isDemo = isDemo,
                    onSaved = onTestCreated,
                    onError = { e -> showMessage("Save failed: ${e.message ?: "unknown error"}") }
                )
            },
            enabled = !uploadingCover && !isSaving && title.isNotBlank() && durationStr.isNotBlank() && selectedBatchIds.isNotEmpty() && (!isPaid || priceStr.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSaving) "Saving..." else "Create Test")
        }
    }
}
