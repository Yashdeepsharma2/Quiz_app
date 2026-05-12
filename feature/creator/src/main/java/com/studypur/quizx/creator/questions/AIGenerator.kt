package com.studypur.quizx.creator.questions

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.config.FirebaseConfig
import kotlinx.coroutines.tasks.await

/**
 * Calls the `generateAIQuestions` Cloud Function and feeds the raw text
 * through [QuestionParser] so the existing parser handles malformed JSON
 * fallbacks gracefully.
 */
object AIGenerator {

    suspend fun generateQuestions(
        topic: String,
        count: Int,
        difficulty: String
    ): List<ParsedQuestion> {
        val payload = mapOf(
            "topic" to topic,
            "count" to count,
            "difficulty" to difficulty
        )
        val result = FirebaseFunctions.getInstance()
            .getHttpsCallable(FirebaseConfig.Function.GENERATE_AI_QUESTIONS)
            .call(payload)
            .await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
            ?: throw Exception("Empty response from AI generator")
        val rawText = (data["rawText"] as? String).orEmpty()
        if (rawText.isBlank()) throw Exception("AI returned no content. Try again.")

        return QuestionParser.parseBulkText(rawText)
            .map { it.copy(topic = topic) }
    }
}
