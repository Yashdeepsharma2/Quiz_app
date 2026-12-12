package com.studypur.quizx.result.analysis

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studypur.quizx.common.Logger
import com.studypur.quizx.result.ResultModel
import com.studypur.quizx.result.view.GetResult
import com.studypur.quizx.result_engine.AnalysisEngine
import com.studypur.quizx.result_engine.AnalysisResult

@Composable
fun AnalysisScreen(attemptId: String) {
    var result by remember { mutableStateOf<ResultModel?>(null) }
    var analysis by remember { mutableStateOf<AnalysisResult?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(attemptId) {
        try {
            val res = GetResult.getResult(attemptId)
            if (res != null) {
                result = res
                analysis = AnalysisEngine.analyze(res)
            }
        } catch (e: Exception) {
            Logger.e("AnalysisScreen", "load failed", e)
        }
        isLoading = false
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (result == null || analysis == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.ui_analysis_data_not_found))
        }
    } else {
        // Local non-null shadow so the deep Column scope doesn't lose
        // the smart-cast — `analysis` is a delegated `var` so Kotlin
        // can't carry the null check through. requireNotNull is
        // semantically equivalent to `!!` but makes the failure mode
        // explicit (IllegalStateException with a clear message).
        val analysis = requireNotNull(analysis)
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.ui_performance_analysis), style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(24.dp))

            Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Overall Accuracy: ${String.format("%.2f", analysis.accuracyPercentage)}%", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(stringResource(R.string.ui_summary), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = analysis.performanceSummary, style = MaterialTheme.typography.bodyLarge)

                    Spacer(modifier = Modifier.height(24.dp))
                    Text(stringResource(R.string.ui_swot_analysis), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (analysis.strongTopics.isNotEmpty()) {
                        Text(stringResource(R.string.ui_strengths), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
                        analysis.strongTopics.forEach { topic ->
                            Text("• $topic (>= 70%)", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (analysis.weakTopics.isNotEmpty()) {
                        Text(stringResource(R.string.ui_weaknesses), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                        analysis.weakTopics.forEach { topic ->
                            Text("• $topic (< 50%)", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (analysis.strongTopics.isEmpty() && analysis.weakTopics.isEmpty()) {
                        Text(stringResource(R.string.ui_no_specific_topic_strengths_or_weaknesses_detected), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
