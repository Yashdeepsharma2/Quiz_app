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

    suspend fun enhanceExplanation(
        topic: String,
        question: String,
        currentExplanation: String
    ): String {
        val payload = mapOf(
            "topic" to topic,
            "question" to question,
            "currentExplanation" to currentExplanation
        )
        val result = FirebaseFunctions.getInstance()
            .getHttpsCallable(FirebaseConfig.Function.ENHANCE_AI_EXPLANATION)
            .call(payload)
            .await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
            ?: throw Exception("Empty response from AI enhancer")
        return (data["text"] as? String).orEmpty()
    }

    suspend fun translateQuestion(
        parsedQuestion: ParsedQuestion,
        targetLanguage: String
    ): ParsedQuestion {
        // We use Gson to serialize the object, send it to the server, and deserialize the response.
        val gson = com.google.gson.Gson()
        val questionPayload = gson.fromJson(gson.toJson(parsedQuestion), Map::class.java)

        val payload = mapOf(
            "questionPayload" to questionPayload,
            "targetLanguage" to targetLanguage
        )

        val result = FirebaseFunctions.getInstance()
            .getHttpsCallable(FirebaseConfig.Function.TRANSLATE_QUESTION)
            .call(payload)
            .await()

        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
            ?: throw Exception("Empty response from AI translator")

        val rawText = (data["rawText"] as? String).orEmpty()
        if (rawText.isBlank()) throw Exception("AI returned no content.")

        return try {
            gson.fromJson(rawText, ParsedQuestion::class.java)
        } catch (e: Exception) {
            throw Exception("Failed to parse translated question: ${e.message}")
        }
    }
}
