package com.studypur.quizx.result_engine

import com.studypur.quizx.result.ResultModel

data class AnalysisResult(
    val accuracyPercentage: Double,
    val performanceSummary: String,
    val strongTopics: List<String>,
    val weakTopics: List<String>
)

object AnalysisEngine {
    fun analyze(result: ResultModel): AnalysisResult {
        val accuracy = result.accuracy

        val summary = when {
            accuracy >= 80.0 -> "Excellent! You have a strong grasp of the material."
            accuracy >= 60.0 -> "Good job. You are proficient, but there is room for improvement."
            accuracy >= 40.0 -> "Average. Focus on revising your weak areas."
            else -> "Needs Improvement. Thorough revision of the concepts is recommended."
        }

        val strongTopics = mutableListOf<String>()
        val weakTopics = mutableListOf<String>()

        result.topicPerformance.forEach { (topic, perf) ->
            if (topic != "Uncategorized") {
                if (perf >= 70.0) {
                    strongTopics.add(topic)
                } else if (perf < 50.0) {
                    weakTopics.add(topic)
                }
            }
        }

        return AnalysisResult(
            accuracyPercentage = accuracy,
            performanceSummary = summary,
            strongTopics = strongTopics,
            weakTopics = weakTopics
        )
    }
}
