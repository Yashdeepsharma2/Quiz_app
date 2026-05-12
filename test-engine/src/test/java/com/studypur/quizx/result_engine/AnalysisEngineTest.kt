package com.studypur.quizx.result_engine

import com.google.common.truth.Truth.assertThat
import com.studypur.quizx.result.ResultModel
import org.junit.Test

class AnalysisEngineTest {

    private fun result(
        accuracy: Double = 0.0,
        topics: Map<String, Double> = emptyMap()
    ) = ResultModel(
        resultId = "r1",
        accuracy = accuracy,
        topicPerformance = topics
    )

    @Test
    fun `accuracy 80 or above produces excellent summary`() {
        val analysis = AnalysisEngine.analyze(result(accuracy = 80.0))
        assertThat(analysis.performanceSummary).startsWith("Excellent")

        val analysisHigher = AnalysisEngine.analyze(result(accuracy = 95.0))
        assertThat(analysisHigher.performanceSummary).startsWith("Excellent")
    }

    @Test
    fun `accuracy 60 to 80 produces good summary`() {
        val analysis = AnalysisEngine.analyze(result(accuracy = 60.0))
        assertThat(analysis.performanceSummary).startsWith("Good job")

        val edge = AnalysisEngine.analyze(result(accuracy = 79.99))
        assertThat(edge.performanceSummary).startsWith("Good job")
    }

    @Test
    fun `accuracy 40 to 60 produces average summary`() {
        val analysis = AnalysisEngine.analyze(result(accuracy = 40.0))
        assertThat(analysis.performanceSummary).startsWith("Average")
    }

    @Test
    fun `accuracy below 40 produces needs improvement summary`() {
        val analysis = AnalysisEngine.analyze(result(accuracy = 39.99))
        assertThat(analysis.performanceSummary).startsWith("Needs Improvement")

        val zero = AnalysisEngine.analyze(result(accuracy = 0.0))
        assertThat(zero.performanceSummary).startsWith("Needs Improvement")
    }

    @Test
    fun `topics at or above 70 percent are classified as strong`() {
        val analysis = AnalysisEngine.analyze(
            result(
                accuracy = 70.0,
                topics = mapOf(
                    "Algebra" to 70.0,
                    "Geometry" to 90.0
                )
            )
        )

        assertThat(analysis.strongTopics).containsExactly("Algebra", "Geometry")
        assertThat(analysis.weakTopics).isEmpty()
    }

    @Test
    fun `topics below 50 percent are classified as weak`() {
        val analysis = AnalysisEngine.analyze(
            result(
                topics = mapOf(
                    "Algebra" to 49.99,
                    "Geometry" to 30.0
                )
            )
        )

        assertThat(analysis.weakTopics).containsExactly("Algebra", "Geometry")
        assertThat(analysis.strongTopics).isEmpty()
    }

    @Test
    fun `topics between 50 and 70 percent are neither strong nor weak`() {
        // The "middle ground" — explicitly neither bucket — is intentional;
        // the UI only highlights extremes so the user focuses on actionable
        // areas. Codify that contract here.
        val analysis = AnalysisEngine.analyze(
            result(
                topics = mapOf(
                    "Trigonometry" to 50.0,
                    "Calculus" to 69.99
                )
            )
        )

        assertThat(analysis.strongTopics).isEmpty()
        assertThat(analysis.weakTopics).isEmpty()
    }

    @Test
    fun `Uncategorized topic is excluded from both buckets`() {
        // Server marks questions without an assigned topic as
        // "Uncategorized"; surfacing it as a strong/weak area would be
        // misleading because it isn't a real subject.
        val analysis = AnalysisEngine.analyze(
            result(
                topics = mapOf(
                    "Uncategorized" to 0.0,
                    "Algebra" to 90.0
                )
            )
        )

        assertThat(analysis.strongTopics).containsExactly("Algebra")
        assertThat(analysis.weakTopics).isEmpty()
    }

    @Test
    fun `accuracy is propagated unchanged to the result`() {
        val analysis = AnalysisEngine.analyze(result(accuracy = 73.5))
        assertThat(analysis.accuracyPercentage).isEqualTo(73.5)
    }

    @Test
    fun `empty topic map produces empty strong and weak lists`() {
        val analysis = AnalysisEngine.analyze(result(topics = emptyMap()))
        assertThat(analysis.strongTopics).isEmpty()
        assertThat(analysis.weakTopics).isEmpty()
    }
}
