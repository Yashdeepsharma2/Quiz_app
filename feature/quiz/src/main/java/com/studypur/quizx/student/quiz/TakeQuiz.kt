package com.studypur.quizx.student.quiz

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.test_engine.TimerManager
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import com.studypur.quizx.ui.state.SecureScreen
import org.json.JSONArray
import org.json.JSONObject

/**
 * Test-taking screen.
 *
 * Architecture: this Composable is presentation-only. All loading,
 * answer persistence, cheating-violation tracking, and submit live in
 * [TakeQuizViewModel]. The timer ticks in [TimerManager] (a per-screen
 * instance held in `remember`) and the screen wires the
 * `onTimeUp` callback into the VM's submit method.
 *
 * Reference implementation for the Repository migration; see
 * `docs/REPOSITORY_MIGRATION_GUIDE.md`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TakeQuiz(
    testId: String,
    language: String = "English",
    onTestCompleted: (String) -> Unit,
    viewModel: TakeQuizViewModel = hiltViewModel()
) {
    SecureScreen()
    val context = LocalContext.current
    FullscreenAttemptMode(context)
    val showMessage = AppMessage.show()
    val coroutineScope = rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    LaunchedEffect(testId) { viewModel.load(testId) }
    val state by viewModel.state.collectAsState()

    // Per-screen timer. The VM tells us how long to count down via
    // `initialDurationSeconds`; we own the actual ticking (UI concern).
    val timerManager = remember { TimerManager() }
    val timeRemaining by timerManager.timeRemaining.collectAsState()

    fun runSubmit() {
        viewModel.saveCurrentProgress()
        viewModel.submit(
            onSuccess = { id ->
                if (!NetworkUtils.isNetworkAvailable(context)) {
                    showMessage("Test saved locally. Sync pending.")
                }
                onTestCompleted(id)
            },
            onFailure = { e ->
                showMessage("Submit failed: ${e.message}")
            }
        )
    }

    // Start the countdown the moment the VM tells us the duration.
    LaunchedEffect(state.initialDurationSeconds, state.attempt?.attemptId, state.isPaused) {
        val seconds = state.initialDurationSeconds ?: return@LaunchedEffect
        if (state.isPaused) {
            timerManager.setTimeRemaining(seconds)
            return@LaunchedEffect
        }
        timerManager.startTimer(
            durationSeconds = seconds,
            coroutineScope = coroutineScope,
            onTimeUp = { runSubmit() }
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.isSubmitting, state.isPaused, state.attempt?.attemptId, state.cheatViolations) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && !state.isSubmitting && !state.isPaused && state.attempt != null) {
                val shouldAutoSubmit = viewModel.recordCheatViolation()
                if (shouldAutoSubmit) {
                    showMessage("Test auto-submitted due to multiple cheating violations.")
                    timerManager.stopTimer()
                    runSubmit()
                } else {
                    showMessage("Warning: Do not switch apps during a test! Violation ${state.cheatViolations + 1}/3")
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.saveCurrentProgress()
            lifecycleOwner.lifecycle.removeObserver(observer)
            timerManager.stopTimer()
        }
    }

    var showPalette by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }
    var showRoughWork by remember { mutableStateOf(false) }
    var lockedSections by remember(state.attempt?.attemptId) { mutableStateOf<Set<String>>(emptySet()) }
    var questionScale by remember(state.attempt?.attemptId) { mutableFloatStateOf(1f) }
    var fitToScreen by remember(state.attempt?.attemptId) { mutableStateOf(false) }

    val sections = remember(state.questions) { state.questions.quizSections() }
    val currentSection = state.questions.getOrNull(state.currentIndex)?.sectionName().orEmpty()
    val currentSectionIndex = sections.indexOfFirst { it.name == currentSection }.coerceAtLeast(0)

    LaunchedEffect(state.attempt?.attemptId, sections, state.currentIndex) {
        if (sections.isNotEmpty()) {
            val previousSections = sections.take(currentSectionIndex).map { it.name }.toSet()
            lockedSections = lockedSections + previousSections
        }
    }

    var sectionRemainingSeconds by remember(state.attempt?.attemptId, currentSection) {
        mutableLongStateOf(sectionDurationSeconds(sections.getOrNull(currentSectionIndex), state.test?.duration ?: 0, state.questions.size))
    }

    LaunchedEffect(currentSection, state.attempt?.attemptId) {
        sectionRemainingSeconds = sectionDurationSeconds(
            sections.getOrNull(currentSectionIndex),
            state.test?.duration ?: 0,
            state.questions.size
        )
    }

    LaunchedEffect(currentSection, state.isPaused, state.isSubmitting) {
        if (currentSection.isBlank() || state.isPaused || state.isSubmitting) return@LaunchedEffect
        while (sectionRemainingSeconds > 0 && !state.isPaused && !state.isSubmitting) {
            kotlinx.coroutines.delay(1000L)
            sectionRemainingSeconds -= 1
        }
        if (sectionRemainingSeconds == 0L && !state.isSubmitting && !state.isPaused) {
            lockedSections = lockedSections + currentSection
            val nextSection = sections.drop(currentSectionIndex + 1).firstOrNull()
            if (nextSection != null) {
                viewModel.setCurrentIndex(nextSection.startIndex)
                showMessage("Section time ended. Moving to ${nextSection.name}.")
            } else {
                showSubmitConfirm = true
            }
        }
    }

    LaunchedEffect(state.questions.getOrNull(state.currentIndex)?.questionId, state.isPaused, state.isSubmitting) {
        val questionId = state.questions.getOrNull(state.currentIndex)?.questionId ?: return@LaunchedEffect
        while (!state.isPaused && !state.isSubmitting && state.attempt != null) {
            kotlinx.coroutines.delay(1000L)
            viewModel.addQuestionTime(questionId, 1000L)
        }
    }

    when {
        state.isLoading -> LoadingState()
        state.error != null && state.questions.isEmpty() -> ErrorState(
            isOffline = !NetworkUtils.isNetworkAvailable(context),
            description = "We couldn't load this test.",
            onRetry = { viewModel.load(testId) }
        )
        state.questions.isEmpty() || state.attempt == null -> EmptyState(
            title = "Test unavailable",
            description = "Failed to load test or test has no questions."
        )
        else -> TakeQuizContent(
            state = state,
            timeRemaining = timeRemaining,
            language = language,
            questionScale = questionScale,
            fitToScreen = fitToScreen,
            showPalette = showPalette,
            onTogglePalette = { showPalette = !showPalette },
            onOpenRoughWork = { showRoughWork = true },
            onZoomIn = {
                fitToScreen = false
                questionScale = (questionScale + 0.1f).coerceAtMost(1.6f)
            },
            onZoomOut = {
                fitToScreen = false
                questionScale = (questionScale - 0.1f).coerceAtLeast(0.8f)
            },
            onToggleFitToScreen = {
                fitToScreen = !fitToScreen
                questionScale = if (!fitToScreen) 0.9f else 1f
            },
            onJumpTo = { idx ->
                viewModel.setCurrentIndex(idx)
                showPalette = false
            },
            onSelectAnswer = { questionId, optionKey ->
                // Light tactile cue on every answer tap so the user
                // gets confirmation the option registered, even on
                // devices without sound. No audio feedback here —
                // overplaying ticks during a 60-question quiz would
                // be annoying.
                com.studypur.quizx.ui.feedback.Feedback.lightTick(haptics)
                viewModel.selectAnswer(questionId, optionKey)
            },
            onClearAnswer = viewModel::clearAnswer,
            onToggleMark = viewModel::toggleMarkedForReview,
            onPrev = viewModel::prevQuestion,
            onNext = viewModel::nextQuestion,
            onSectionJump = { section ->
                if (section.name !in lockedSections) {
                    viewModel.setCurrentIndex(section.startIndex)
                    showPalette = false
                }
            },
            sections = sections,
            lockedSections = lockedSections,
            sectionRemainingSeconds = sectionRemainingSeconds,
            onSubmit = { showSubmitConfirm = true },
            onPause = {
                timerManager.stopTimer()
                viewModel.pause(timeRemaining)
                showMessage("Quiz paused.")
            },
            onResume = {
                viewModel.resume(timeRemaining)
                showMessage("Quiz resumed.")
            },
            onForceSubmit = {
                showSubmitConfirm = true
            }
        )
    }

    val activeAttempt = state.attempt
    if (showRoughWork && activeAttempt != null) {
        RoughWorkDialog(
            context = context,
            attemptId = activeAttempt.attemptId,
            onDismiss = { showRoughWork = false }
        )
    }

    if (showSubmitConfirm) {
        AlertDialog(
            onDismissRequest = { if (!state.isSubmitting) showSubmitConfirm = false },
            title = { Text("Submit attempt?") },
            text = { Text("This will force-submit your current answers. You cannot edit this attempt after submission.") },
            confirmButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = {
                        showSubmitConfirm = false
                        // Stronger pulse + click sound on submit — this is
                        // a one-shot commit and the user wants to feel the
                        // weight of the action.
                        com.studypur.quizx.ui.feedback.Feedback.confirmPulse(haptics)
                        com.studypur.quizx.ui.feedback.Feedback.playClick(context)
                        timerManager.stopTimer()
                        runSubmit()
                    }
                ) {
                    Text(if (state.isSubmitting) "Submitting..." else "Submit now")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = { showSubmitConfirm = false }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TakeQuizContent(
    state: TakeQuizUiState,
    timeRemaining: Long,
    language: String,
    questionScale: Float,
    fitToScreen: Boolean,
    showPalette: Boolean,
    onTogglePalette: () -> Unit,
    onOpenRoughWork: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onToggleFitToScreen: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onSelectAnswer: (questionId: String, optionKey: String) -> Unit,
    onClearAnswer: (questionId: String) -> Unit,
    onToggleMark: (questionId: String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSectionJump: (QuizSection) -> Unit,
    sections: List<QuizSection>,
    lockedSections: Set<String>,
    sectionRemainingSeconds: Long,
    onSubmit: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onForceSubmit: () -> Unit
) {
    val questions = state.questions
    val currentQuestion = questions[state.currentIndex]
    val currentSection = currentQuestion.sectionName()
    val sectionFormatted = String.format("%02d:%02d", sectionRemainingSeconds / 60, sectionRemainingSeconds % 60)
    val questionTextStyle = scaledStyle(MaterialTheme.typography.titleLarge, questionScale)
    val optionTextStyle = scaledStyle(MaterialTheme.typography.bodyLarge, questionScale)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val formatted = String.format("%02d:%02d", timeRemaining / 60, timeRemaining % 60)
                    // liveRegion = Polite makes TalkBack announce the time
                    // periodically so blind users know how much time is
                    // left without manually exploring the app bar.
                    Text(
                        "Time: $formatted",
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = "Time remaining $formatted"
                        }
                    )
                },
                actions = {
                    Text(
                        language,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        "Section: $sectionFormatted",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    TextButton(
                        onClick = onOpenRoughWork
                    ) {
                        Text("Rough")
                    }
                    TextButton(
                        onClick = onZoomOut
                    ) {
                        Text("A-")
                    }
                    TextButton(
                        onClick = onZoomIn
                    ) {
                        Text("A+")
                    }
                    TextButton(
                        onClick = onToggleFitToScreen
                    ) {
                        Text(if (fitToScreen) "Scroll" else "Fit")
                    }
                    TextButton(
                        enabled = !state.isSubmitting,
                        onClick = if (state.isPaused) onResume else onPause
                    ) {
                        Text(if (state.isPaused) "Resume" else "Pause")
                    }
                    TextButton(
                        enabled = !state.isSubmitting,
                        onClick = onForceSubmit
                    ) {
                        Text("Submit")
                    }
                    IconButton(onClick = onTogglePalette) { Text("Palette") }
                }
            )
        }
    ) { paddingValues ->
        val contentModifier = if (fitToScreen) {
            Modifier.fillMaxSize().padding(paddingValues).padding(16.dp)
        } else {
            Modifier.fillMaxSize().padding(paddingValues).verticalScroll(rememberScrollState()).padding(16.dp)
        }
        Column(modifier = contentModifier) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sections, key = { it.name }) { section ->
                    val isLocked = section.name in lockedSections
                    val isCurrent = section.name == currentSection
                    Button(
                        enabled = !isLocked && !state.isPaused,
                        onClick = { onSectionJump(section) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCurrent) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Text(if (isLocked) "${section.name} locked" else section.name)
                    }
                }
            }
            if (state.isPaused) {
                Text(
                    text = "Quiz paused. Tap Resume to continue.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                )
            }
            if (showPalette) {
                Text("Question Palette", style = MaterialTheme.typography.titleMedium)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxWidth().height(150.dp).padding(vertical = 8.dp)
                ) {
                    itemsIndexed(questions) { index, q ->
                        val isAnswered = state.selectedAnswers.containsKey(q.questionId)
                        val isMarked = state.markedForReview.contains(q.questionId)
                        val isLocked = q.sectionName() in lockedSections

                        // Semantic palette: marked / answered / unanswered.
                        val (bgColor, fgColor) = when {
                            isLocked -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                            isMarked -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                            isAnswered -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(bgColor)
                                .clickable(enabled = !state.isPaused && !isLocked) { onJumpTo(index) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${index + 1}", color = fgColor)
                        }
                    }
                }
                Divider()
                Spacer(modifier = Modifier.height(16.dp))
            }

            Text(
                "Q: ${state.currentIndex + 1}/${questions.size}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = currentQuestion.questionText, style = questionTextStyle)
            Spacer(modifier = Modifier.height(16.dp))

            val options = listOf(
                "A" to currentQuestion.optionA,
                "B" to currentQuestion.optionB,
                "C" to currentQuestion.optionC,
                "D" to currentQuestion.optionD
            )

            options.forEach { (optionKey, optionText) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable(enabled = !state.isPaused) { onSelectAnswer(currentQuestion.questionId, optionKey) }
                ) {
                    RadioButton(
                        selected = state.selectedAnswers[currentQuestion.questionId] == optionKey,
                        onClick = null,
                        enabled = !state.isPaused
                    )
                    Text(
                        text = "$optionKey. $optionText",
                        modifier = Modifier.padding(start = 8.dp),
                        style = optionTextStyle
                    )
                }
            }
            TextButton(
                onClick = { onClearAnswer(currentQuestion.questionId) },
                enabled = !state.isPaused && state.selectedAnswers.containsKey(currentQuestion.questionId)
            ) {
                Text("Clear response")
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Button(onClick = onPrev, enabled = state.currentIndex > 0 && !state.isPaused) { Text("Prev") }

                Button(
                    onClick = { onToggleMark(currentQuestion.questionId) },
                    enabled = !state.isPaused,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.markedForReview.contains(currentQuestion.questionId))
                            MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Text(
                        "Mark",
                        color = if (state.markedForReview.contains(currentQuestion.questionId))
                            MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                if (state.currentIndex < questions.size - 1) {
                    Button(onClick = onNext, enabled = !state.isPaused) { Text("Next") }
                } else {
                    Button(onClick = onSubmit, enabled = !state.isSubmitting && !state.isPaused) {
                        Text(if (state.isSubmitting) "..." else "Submit")
                    }
                }
            }
        }
    }
}

@Composable
private fun RoughWorkDialog(
    context: Context,
    attemptId: String,
    onDismiss: () -> Unit
) {
    var pages by remember(attemptId) { mutableStateOf(loadRoughPages(context, attemptId)) }
    var pageIndex by remember(attemptId) { mutableStateOf(0) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val page = pages.getOrElse(pageIndex) { RoughPage() }

    LaunchedEffect(attemptId, pages) {
        saveRoughPages(context, attemptId, pages)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rough work") },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Page ${pageIndex + 1}/${pages.size}")
                    Row {
                        TextButton(
                            enabled = pageIndex > 0,
                            onClick = { pageIndex -= 1 }
                        ) { Text("Prev") }
                        TextButton(
                            enabled = pageIndex < pages.lastIndex,
                            onClick = { pageIndex += 1 }
                        ) { Text("Next") }
                        TextButton(
                            onClick = {
                                pages = pages + RoughPage()
                                pageIndex = pages.lastIndex + 1
                            }
                        ) { Text("New") }
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(pageIndex) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activeStroke = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.size > 1) {
                                        pages = pages.updatePage(pageIndex) {
                                            it.copy(strokes = it.strokes + RoughStroke(activeStroke), redoStrokes = emptyList())
                                        }
                                    }
                                    activeStroke = emptyList()
                                },
                                onDragCancel = {
                                    activeStroke = emptyList()
                                }
                            )
                        }
                ) {
                    (page.strokes + RoughStroke(activeStroke).takeIf { activeStroke.size > 1 }.asList()).forEach { stroke ->
                        val path = Path()
                        stroke.points.forEachIndexed { index, point ->
                            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                        }
                        drawPath(
                            path = path,
                            color = androidx.compose.ui.graphics.Color.Black,
                            style = Stroke(width = 4f, cap = StrokeCap.Round)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = page.strokes.isNotEmpty(),
                        onClick = {
                            val last = page.strokes.last()
                            pages = pages.updatePage(pageIndex) {
                                it.copy(
                                    strokes = it.strokes.dropLast(1),
                                    redoStrokes = it.redoStrokes + last
                                )
                            }
                        }
                    ) { Text("Undo") }
                    TextButton(
                        enabled = page.redoStrokes.isNotEmpty(),
                        onClick = {
                            val redo = page.redoStrokes.last()
                            pages = pages.updatePage(pageIndex) {
                                it.copy(
                                    strokes = it.strokes + redo,
                                    redoStrokes = it.redoStrokes.dropLast(1)
                                )
                            }
                        }
                    ) { Text("Redo") }
                    TextButton(
                        onClick = {
                            pages = pages.updatePage(pageIndex) { RoughPage() }
                        }
                    ) { Text("Clear") }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("π", "√", "∑", "∞", "≤", "≥", "≠", "±", "÷", "×")) { symbol ->
                        Button(
                            onClick = {
                                pages = pages.updatePage(pageIndex) {
                                    it.copy(notes = (it.notes + symbol))
                                }
                            }
                        ) {
                            Text(symbol)
                        }
                    }
                }

                OutlinedTextField(
                    value = page.notes,
                    onValueChange = { next ->
                        pages = pages.updatePage(pageIndex) { it.copy(notes = next) }
                    },
                    label = { Text("Math notes") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun FullscreenAttemptMode(context: Context) {
    DisposableEffect(context) {
        val activity = context.findActivity()
        val window = activity?.window
        val decorView = window?.decorView
        val previousFlags = decorView?.systemUiVisibility ?: 0
        if (window != null && decorView != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
                window.insetsController?.systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility =
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
        }
        onDispose {
            if (window != null && decorView != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.insetsController?.show(android.view.WindowInsets.Type.systemBars())
                } else {
                    @Suppress("DEPRECATION")
                    decorView.systemUiVisibility = previousFlags
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun scaledStyle(style: TextStyle, scale: Float): TextStyle =
    style.copy(
        fontSize = ((style.fontSize.takeIf { it != androidx.compose.ui.unit.TextUnit.Unspecified }?.value ?: 16f) * scale).sp
    )

private data class QuizSection(
    val name: String,
    val startIndex: Int,
    val questionCount: Int
)

private fun Question.sectionName(): String =
    subject.trim().ifBlank { "General" }

private fun List<Question>.quizSections(): List<QuizSection> {
    if (isEmpty()) return emptyList()
    val sections = mutableListOf<QuizSection>()
    var currentName = first().sectionName()
    var currentStart = 0
    forEachIndexed { index, question ->
        val name = question.sectionName()
        if (name != currentName) {
            sections += QuizSection(
                name = currentName,
                startIndex = currentStart,
                questionCount = index - currentStart
            )
            currentName = name
            currentStart = index
        }
    }
    sections += QuizSection(
        name = currentName,
        startIndex = currentStart,
        questionCount = size - currentStart
    )
    return sections
}

private fun sectionDurationSeconds(
    section: QuizSection?,
    testDurationMinutes: Int,
    totalQuestions: Int
): Long {
    if (section == null || totalQuestions <= 0 || testDurationMinutes <= 0) return 0L
    val totalSeconds = testDurationMinutes * 60L
    return ((totalSeconds * section.questionCount) / totalQuestions).coerceAtLeast(1L)
}

private data class RoughStroke(val points: List<Offset> = emptyList())

private data class RoughPage(
    val strokes: List<RoughStroke> = emptyList(),
    val redoStrokes: List<RoughStroke> = emptyList(),
    val notes: String = ""
)

private fun <T> T?.asList(): List<T> = if (this == null) emptyList() else listOf(this)

private fun List<RoughPage>.updatePage(index: Int, transform: (RoughPage) -> RoughPage): List<RoughPage> =
    mapIndexed { i, page -> if (i == index) transform(page) else page }

private fun roughPrefs(context: Context) =
    context.applicationContext.getSharedPreferences("rough_work", Context.MODE_PRIVATE)

private fun loadRoughPages(context: Context, attemptId: String): List<RoughPage> {
    val raw = roughPrefs(context).getString(attemptId, null) ?: return listOf(RoughPage())
    return runCatching {
        val array = JSONArray(raw)
        List(array.length()) { pageIndex ->
            val page = array.getJSONObject(pageIndex)
            val strokesArray = page.optJSONArray("strokes") ?: JSONArray()
            val strokes = List(strokesArray.length()) { strokeIndex ->
                val pointsArray = strokesArray.getJSONArray(strokeIndex)
                RoughStroke(
                    points = List(pointsArray.length()) { pointIndex ->
                        val point = pointsArray.getJSONArray(pointIndex)
                        Offset(point.getDouble(0).toFloat(), point.getDouble(1).toFloat())
                    }
                )
            }
            RoughPage(strokes = strokes, notes = page.optString("notes"))
        }.ifEmpty { listOf(RoughPage()) }
    }.getOrDefault(listOf(RoughPage()))
}

private fun saveRoughPages(context: Context, attemptId: String, pages: List<RoughPage>) {
    val array = JSONArray()
    pages.forEach { page ->
        val pageObject = JSONObject()
        pageObject.put("notes", page.notes)
        val strokesArray = JSONArray()
        page.strokes.forEach { stroke ->
            val pointsArray = JSONArray()
            stroke.points.forEach { point ->
                pointsArray.put(JSONArray().put(point.x).put(point.y))
            }
            strokesArray.put(pointsArray)
        }
        pageObject.put("strokes", strokesArray)
        array.put(pageObject)
    }
    roughPrefs(context).edit().putString(attemptId, array.toString()).apply()
}
