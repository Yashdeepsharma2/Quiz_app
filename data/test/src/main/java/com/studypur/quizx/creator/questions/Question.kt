package com.studypur.quizx.creator.questions

/**
 * Public question metadata stored in `questions/{questionId}`. Anything readable
 * by students belongs here. Correct answers and explanations live in [QuestionPrivate]
 * and are never available in student-facing question documents.
 */
data class Question(
    val questionId: String = "",
    val testId: String = "",
    val questionText: String = "",
    val optionA: String = "",
    val optionB: String = "",
    val optionC: String = "",
    val optionD: String = "",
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
    val section: String = "",
    val orderIndex: Int = 0
)

/**
 * Private question payload stored in `questionsPrivate/{questionId}`. Firestore
 * rules restrict editing and reading to the test creator. The grading function
 * embeds the review in the submitting student’s result.
 */
data class QuestionPrivate(
    val questionId: String = "",
    val testId: String = "",
    val correctAnswer: String = "",
    val explanation: String = "",
    val explanationImage: String = "",
    val type: String = "MULTIPLE_CHOICE",
    val section: String = "",
    val orderIndex: Int = 0
)
