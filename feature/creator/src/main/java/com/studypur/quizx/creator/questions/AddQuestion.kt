package com.studypur.quizx.creator.questions

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.creator.components.GroupedCategoryPicker
import com.studypur.quizx.creator.components.RichTextDisplay
import com.studypur.quizx.creator.components.QuestionBuilderForm
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun AddQuestion(
    testId: String,
    onQuestionAdded: () -> Unit,
    viewModel: AddQuestionViewModel = hiltViewModel()
) {
    var selectedTabIndex by remember { mutableStateOf(0) }
    val tabs = listOf(
        TabItem("Manual", Icons.Default.Add),
        TabItem("Raw Text", Icons.Default.FormatAlignLeft),
        TabItem("ZIP", Icons.Default.FolderZip),
        TabItem("AI", Icons.Default.AutoAwesome)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            edgePadding = 16.dp,
            indicator = { tabPositions ->
                TabRowDefaults.Indicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            tabs.forEachIndexed { index, tabItem ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = { Text(tabItem.title, fontWeight = FontWeight.Bold) },
                    icon = { Icon(tabItem.icon, contentDescription = tabItem.title) }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            when (selectedTabIndex) {
                0 -> ManualAddTab(testId, onQuestionAdded, viewModel)
                1 -> RawTextAddTab(testId, onQuestionAdded, viewModel)
                2 -> ZipImportTab(testId, onQuestionAdded, viewModel)
                3 -> AiGenerationTab(testId, onQuestionAdded, viewModel)
            }
        }
    }
}

data class TabItem(val title: String, val icon: ImageVector)

@Composable
fun ManualAddTab(
    testId: String,
    onQuestionAdded: () -> Unit,
    viewModel: AddQuestionViewModel
) {
    val vmState by viewModel.state.collectAsState()

    QuestionBuilderForm(
        testId = testId,
        initialPublic = null,
        initialPrivate = null,
        isSaving = vmState.isSaving,
        isEnhancing = vmState.isEnhancingExplanation,
        onSave = { publicQ, privateQ ->
            val finalPublicQ = publicQ.copy(testId = testId)
            val finalPrivateQ = privateQ.copy(testId = testId)

            viewModel.saveOne(
                public = finalPublicQ,
                private = finalPrivateQ,
                onSaved = onQuestionAdded,
                onError = { /* ViewModel handles state, show error if needed */ }
            )
        },
        onCancel = null,
        onEnhanceExplanation = { topic, questionText, currentExplanation, onEnhanced ->
            viewModel.enhanceExplanation(
                topic = topic,
                question = questionText,
                currentExplanation = currentExplanation,
                onEnhanced = onEnhanced,
                onError = { /* show error */ }
            )
        }
    )
}

@Composable
fun RawTextAddTab(
    testId: String,
    onQuestionAdded: () -> Unit,
    viewModel: AddQuestionViewModel
) {
    val vmState by viewModel.state.collectAsState()
    val isSaving = vmState.isSaving
    var rawText by remember { mutableStateOf("") }
    var sectionName by remember { mutableStateOf("") }
    var parsedCount by remember { mutableStateOf(0) }
    val showMessage = AppMessage.show()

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
                Text(
                    "Paste your questions here. Supports various formats (numbered, checkmarks, etc.)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = sectionName,
                    onValueChange = { sectionName = it },
                    label = { Text(stringResource(R.string.ui_target_folder_section_optional)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = rawText,
                    onValueChange = {
                        rawText = it
                    },
                    label = { Text(stringResource(R.string.ui_bulk_questions_text)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    maxLines = 20
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                val parsed = QuestionParser.parseBulkText(rawText)
                val questions = if (sectionName.isNotBlank()) {
                    parsed.map { it.copy(section = sectionName.trim()) }
                } else {
                    parsed
                }
                if (questions.isEmpty()) {
                    showMessage("No questions found to parse.")
                    return@Button
                }

                viewModel.bulkUpload(
                    testId = testId,
                    parsed = questions,
                    onSaved = {
                        showMessage("Added ${questions.size} questions!")
                        rawText = ""
                        parsedCount = 0
                        onQuestionAdded()
                    },
                    onError = { e ->
                        showMessage("Failed to save: ${e.message}")
                    }
                )
            },
            enabled = !isSaving && rawText.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(if (isSaving) "Saving..." else "Parse and Save", modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
fun AiGenerationTab(
    testId: String,
    onQuestionAdded: () -> Unit,
    viewModel: AddQuestionViewModel
) {
    var topic by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("5") }
    var difficulty by remember { mutableStateOf("Medium") }
    // AI generation has its own loading flag because the Gemini call
    // happens before the bulkUpload kicks in; the VM's `isSaving` only
    // reflects the bulkUpload phase.
    var isGenerating by remember { mutableStateOf(false) }
    var rawGeneratedText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val showMessage = AppMessage.show()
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
                Text(
                    "Generate Questions with AI",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text(stringResource(R.string.ui_topic_e_g_python_basics_history_of_india)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = count,
                        onValueChange = { if (it.length <= 2) count = it.filter { char -> char.isDigit() } },
                        label = { Text(stringResource(R.string.ui_count_max_50)) },
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = difficulty,
                        onValueChange = { difficulty = it },
                        label = { Text(stringResource(R.string.ui_difficulty)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        val c = count.toIntOrNull() ?: 0
                        if (c <= 0 || c > 50) {
                            showMessage("Please enter a valid count between 1 and 50")
                            return@Button
                        }

                        isGenerating = true
                        scope.launch {
                            try {
                                val questions = AIGenerator.generateQuestions(topic, c, difficulty)
                                if (questions.isEmpty()) {
                                    showMessage("AI did not generate any valid questions.")
                                    isGenerating = false
                                    return@launch
                                }
                                viewModel.bulkUpload(
                                    testId = testId,
                                    parsed = questions,
                                    onSaved = {
                                        showMessage("Successfully generated and added ${questions.size} questions!")
                                        topic = ""
                                        onQuestionAdded()
                                    },
                                    onError = { e ->
                                        showMessage("Failed to save: ${e.message}")
                                    }
                                )
                            } catch (e: Exception) {
                                Logger.e("AddQuestion", "AI generation failed", e)
                                showMessage("AI Generation Failed: ${e.message}")
                            } finally {
                                isGenerating = false
                            }
                        }
                    },
                    enabled = !isGenerating && topic.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(if (isGenerating) "Generating & Saving..." else "Generate with Gemini", modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
    }
}


@Composable
fun ZipImportTab(
    testId: String,
    onQuestionAdded: () -> Unit,
    viewModel: AddQuestionViewModel
) {
    // Two-phase loading: parsing the ZIP + image upload happens
    // client-side (here), then the bulk question upload happens via VM.
    // We track the parse phase with a local flag because the VM's
    // isSaving only covers the bulk Firestore write.
    var isProcessing by remember { mutableStateOf(false) }
    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var sectionName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val showMessage = AppMessage.show()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            // Very basic filename extraction
            selectedFileName = uri.lastPathSegment?.substringAfterLast("/") ?: "Selected File"

            isProcessing = true
            scope.launch {
                try {
                    val parsed = ZipParser.parseZipAndUploadImages(context, uri, testId)
                    val questions = if (sectionName.isNotBlank()) {
                        parsed.map { it.copy(section = sectionName.trim()) }
                    } else {
                        parsed
                    }
                    if (questions.isEmpty()) {
                        showMessage("No valid questions found in the ZIP.")
                        isProcessing = false
                        return@launch
                    }

                    isProcessing = false
                    viewModel.bulkUpload(
                        testId = testId,
                        parsed = questions,
                        onSaved = {
                            showMessage("Imported ${questions.size} questions from ZIP!")
                            selectedFileName = null
                            onQuestionAdded()
                        },
                        onError = { e ->
                            showMessage("ZIP Import Failed: ${e.message}")
                        }
                    )
                } catch (e: Exception) {
                    Logger.e("AddQuestion", "ZIP import failed", e)
                    showMessage("ZIP Import Failed: ${e.message}")
                    isProcessing = false
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.FolderZip,
                    contentDescription = "ZIP File",
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = sectionName,
                    onValueChange = { sectionName = it },
                    label = { Text(stringResource(R.string.ui_target_folder_section_optional)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(stringResource(R.string.ui_upload_a_zip_file_containing_questions_txt_json_and))
                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { launcher.launch("application/zip") },
                    enabled = !isProcessing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isProcessing) "Processing ZIP & Uploading..." else "Select ZIP File")
                }

                if (selectedFileName != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Selected: $selectedFileName", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
