package com.studypur.quizx.creator.questions

import java.util.UUID

/**
 * Intermediate parsed shape carrying both public + private fields. Parsers and
 * AI generators emit this; upload sites then split it into a public [Question]
 * write to `questions/{id}` and a private [QuestionPrivate] write to
 * `questionsPrivate/{id}`. Never persist this directly.
 */
data class ParsedQuestion(
    val questionId: String = UUID.randomUUID().toString(),
    val testId: String = "",
    val questionText: String = "",
    val optionA: String = "",
    val optionB: String = "",
    val optionC: String = "",
    val optionD: String = "",
    val correctAnswer: String = "",
    val explanation: String = "",
    val explanationImage: String = "",
    val imageUrl: String = "",
    val optionAImageUrl: String = "",
    val optionBImageUrl: String = "",
    val optionCImageUrl: String = "",
    val optionDImageUrl: String = "",
    val marks: Double = 0.0,
    val negativeMarks: Double = 0.0,
    val subject: String = "",
    val topic: String = "",
    val type: String = "MULTIPLE_CHOICE",
    val matchPairs: Map<String, String> = emptyMap(),
    val statements: List<String> = emptyList(),
    val section: String = ""
) {
    fun toPublic(): Question = Question(
        questionId = questionId,
        testId = testId,
        questionText = questionText,
        optionA = optionA,
        optionB = optionB,
        optionC = optionC,
        optionD = optionD,
        imageUrl = imageUrl,
        optionAImageUrl = optionAImageUrl,
        optionBImageUrl = optionBImageUrl,
        optionCImageUrl = optionCImageUrl,
        optionDImageUrl = optionDImageUrl,
        marks = marks,
        negativeMarks = negativeMarks,
        subject = subject,
        topic = topic,
        type = type,
        matchPairs = matchPairs,
        statements = statements,
        section = section
    )

    fun toPrivate(): QuestionPrivate = QuestionPrivate(
        questionId = questionId,
        testId = testId,
        correctAnswer = correctAnswer,
        explanation = explanation,
        explanationImage = explanationImage,
        type = type,
        section = section
    )
}
