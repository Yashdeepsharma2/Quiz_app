package com.studypur.quizx.app

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.studypur.quizx.result.analysis.AnalysisScreen
import com.studypur.quizx.student.quiz.QuizHistory
import com.studypur.quizx.student.quiz.QuizResult
import com.studypur.quizx.student.quiz.QuizReview
import com.studypur.quizx.student.quiz.TakeQuiz
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

internal fun NavGraphBuilder.quizGraph(navController: NavHostController) {
    composable("take_quiz/{testId}/{language}") { backStackEntry ->
        val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
        val language = URLDecoder.decode(
            backStackEntry.arguments?.getString("language") ?: "English",
            StandardCharsets.UTF_8.toString()
        )
        TakeQuiz(testId = testId, language = language, onTestCompleted = { attemptId ->
            navController.navigate("quiz_result/$attemptId") {
                popUpTo("take_quiz/$testId/$language") { inclusive = true }
            }
        })
    }
    composable("take_quiz/{testId}") { backStackEntry ->
        val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
        TakeQuiz(testId = testId, onTestCompleted = { attemptId ->
            navController.navigate("quiz_result/$attemptId") {
                popUpTo("take_quiz/$testId") { inclusive = true }
            }
        })
    }
    composable("quiz_result/{attemptId}") { backStackEntry ->
        val attemptId = backStackEntry.arguments?.getString("attemptId") ?: return@composable
        QuizResult(
            attemptId = attemptId,
            onReviewClick = { id -> navController.navigate("quiz_review/$id") },
            onAnalysisClick = { id -> navController.navigate("quiz_analysis/$id") }
        )
    }
    composable("quiz_review/{attemptId}") { backStackEntry ->
        val attemptId = backStackEntry.arguments?.getString("attemptId") ?: return@composable
        QuizReview(attemptId = attemptId)
    }
    composable("quiz_analysis/{attemptId}") { backStackEntry ->
        val attemptId = backStackEntry.arguments?.getString("attemptId") ?: return@composable
        AnalysisScreen(attemptId = attemptId)
    }
    composable("quiz_history") {
        QuizHistory(
            onBackClick = { navController.popBackStack() },
            onResultClick = { attemptId -> navController.navigate("quiz_result/$attemptId") }
        )
    }
}
