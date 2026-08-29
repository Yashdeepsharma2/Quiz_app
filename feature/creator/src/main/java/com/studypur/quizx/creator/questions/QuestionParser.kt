package com.studypur.quizx.creator.questions

import java.util.UUID
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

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
        type = type,
        section = section
    )
}

object QuestionParser {

    private val questionStartRegex = Regex("^(?:Q\\s*\\d+|Question\\s*\\d+|\\d+|प्रश्न\\s*\\d+)[\\.\\:\\)]\\s*(.*)", RegexOption.IGNORE_CASE)
    private val optionRegex = Regex("^(?:-|\\*)?\\s*(?:[A-D]|[a-d]|[1-4]|अ|ब|स|द|A|B|C|D)[\\.\\)]\\s*(.*)", RegexOption.IGNORE_CASE)
    private val altOptionRegex = Regex("^\\((?:[A-D]|[a-d]|[1-4]|अ|ब|स|द)\\)\\s*(.*)", RegexOption.IGNORE_CASE)
    private val bulletOptionRegex = Regex("^(?:-|\\*)\\s+(.*)")
    private val inlineOptionSplitRegex = Regex("(?=[A-D]\\))|(?=[A-D]\\.)") // Auto split inline options like A) B) C) D)

    // Also matches standalone numbers if they look like an answer indicator
    private val answerRegex = Regex("^(?:Answer|Ans|Correct Answer|उत्तर)\\s*[\\:\\-]\\s*(.*)", RegexOption.IGNORE_CASE)
    private val standaloneAnswerRegex = Regex("^\\s*(?:[A-D1-4])\\s*$", RegexOption.IGNORE_CASE)
    private val explanationRegex = Regex("^(?:Explanation|Exp|व्याख्या)\\s*[\\:\\-]\\s*(.*)", RegexOption.IGNORE_CASE)

    // Used for flexible JSON parsing
    private data class FlexibleJsonQuestion(
        val question: String? = null,
        val text: String? = null, // Alternate for question
        val options: List<String>? = null,
        val answers: List<String>? = null, // Alternate for options
        val answer: String? = null,
        val correctIndex: Int? = null, // Alternate for answer
        val explanation: String? = null,
        val solution: String? = null, // Alternate for explanation
        val type: String? = null,
        val matchPairs: Map<String, String>? = null,
        val statements: List<String>? = null
    )

    fun parseBulkText(rawText: String, defaultMarks: Double = 1.0, defaultNegative: Double = 0.0): List<ParsedQuestion> {
        val questions = mutableListOf<ParsedQuestion>()
        val trimmedRawText = rawText.trim()

        // Try to extract JSON if it's embedded in markdown or other text
        val jsonRegex = Regex("\\[\\s*\\{.*?\\}\\s*\\]", RegexOption.DOT_MATCHES_ALL)
        val jsonMatch = jsonRegex.find(trimmedRawText)
        val jsonTextToParse = jsonMatch?.value ?: trimmedRawText

        // Check if the text is JSON format
        if (jsonTextToParse.startsWith("[") && jsonTextToParse.endsWith("]")) {
            try {
                val typeToken = object : TypeToken<List<FlexibleJsonQuestion>>() {}.type
                val jsonQuestions: List<FlexibleJsonQuestion> = Gson().fromJson(jsonTextToParse, typeToken)

                return jsonQuestions.map { jq ->
                    val qText = jq.question ?: jq.text ?: ""
                    val opts = jq.options ?: jq.answers ?: emptyList()
                    val paddedOpts = opts.toMutableList()
                    while (paddedOpts.size < 4) {
                        paddedOpts.add("")
                    }

                    var ans = ""
                    if (jq.answer != null) {
                        ans = cleanAnswer(jq.answer)
                    } else if (jq.correctIndex != null) {
                        // Assuming correctIndex is 0-based or 1-based (usually 0-based for arrays)
                        // Map it safely: 0->A, 1->B, 2->C, 3->D
                        ans = mapIndexToLetter(jq.correctIndex)
                    }

                    ParsedQuestion(
                        questionId = UUID.randomUUID().toString(),
                        questionText = qText,
                        optionA = paddedOpts.getOrNull(0) ?: "",
                        optionB = paddedOpts.getOrNull(1) ?: "",
                        optionC = paddedOpts.getOrNull(2) ?: "",
                        optionD = paddedOpts.getOrNull(3) ?: "",
                        correctAnswer = ans,
                        explanation = jq.explanation ?: jq.solution ?: "",
                        marks = defaultMarks,
                        negativeMarks = defaultNegative,
                        type = jq.type ?: "MULTIPLE_CHOICE",
                        matchPairs = jq.matchPairs ?: emptyMap(),
                        statements = jq.statements ?: emptyList()
                    )
                }
            } catch (e: Exception) {
                // Fallback to text parsing if JSON parsing fails
            }
        }

        val lines = rawText.lines().map { it.trim() }

        var currentQuestionText = StringBuilder()
        val currentOptions = mutableListOf<String>()
        var currentAnswer = ""
        var currentExplanation = StringBuilder()
        var parsingExplanation = false

        // Helps process inline A) B) C) D) cases that are mixed in the same line
        fun processLineForInlineOptions(line: String) {
            val parts = line.split(inlineOptionSplitRegex).filter { it.isNotBlank() }
            if (parts.size > 1 && parts.any { optionRegex.matches(it.trim()) || altOptionRegex.matches(it.trim()) }) {
                parts.forEach { part ->
                    val optLine = part.trim()
                    var optMatch = optionRegex.matchEntire(optLine)
                    if (optMatch == null) optMatch = altOptionRegex.matchEntire(optLine)

                    if (optMatch != null) {
                        currentOptions.add(optMatch.groupValues[1].trim())
                    } else {
                        // Could be leftover question text
                        if (currentOptions.isEmpty()) {
                            currentQuestionText.append(optLine).append(" ")
                        }
                    }
                }
            } else {
                currentQuestionText.append(line).append("\n")
            }
        }

        fun saveQuestion() {
            if (currentQuestionText.isNotBlank() && currentOptions.isNotEmpty()) {
                // Ensure we have at least 2 options, pad to 4 if needed
                while (currentOptions.size < 4) {
                    currentOptions.add("")
                }

                var ans = currentAnswer
                // Detect inline checkmarks
                for (i in currentOptions.indices) {
                    if (currentOptions[i].contains("✅") || currentOptions[i].contains("✔️") || currentOptions[i].contains("(Correct)") || currentOptions[i].contains("[x]", ignoreCase = true) || currentOptions[i].contains("[v]", ignoreCase = true)) {
                        if (ans.isBlank()) ans = mapIndexToLetter(i)
                        currentOptions[i] = currentOptions[i].replace("✅", "")
                            .replace("✔️", "")
                            .replace("(Correct)", "")
                            .replace("[x]", "", ignoreCase = true)
                            .replace("[v]", "", ignoreCase = true)
                            .trim()
                    }
                }

                questions.add(
                    ParsedQuestion(
                        questionId = UUID.randomUUID().toString(),
                        questionText = currentQuestionText.toString().trim(),
                        optionA = currentOptions.getOrNull(0)?.trim() ?: "",
                        optionB = currentOptions.getOrNull(1)?.trim() ?: "",
                        optionC = currentOptions.getOrNull(2)?.trim() ?: "",
                        optionD = currentOptions.getOrNull(3)?.trim() ?: "",
                        correctAnswer = cleanAnswer(ans),
                        explanation = currentExplanation.toString().trim(),
                        marks = defaultMarks,
                        negativeMarks = defaultNegative,
                        type = "MULTIPLE_CHOICE"
                    )
                )
            }
            // Reset for next
            currentQuestionText.clear()
            currentOptions.clear()
            currentAnswer = ""
            currentExplanation.clear()
            parsingExplanation = false
        }

        for (line in lines) {
            if (line.isEmpty()) {
                parsingExplanation = false
                continue
            }

            // Check if line starts a new question
            val qMatch = questionStartRegex.matchEntire(line)
            if (qMatch != null) {
                saveQuestion()
                currentQuestionText.append(qMatch.groupValues[1])
                continue
            }

            // Check if line is an explicit answer (e.g., Answer: A)
            val ansMatch = answerRegex.matchEntire(line)
            if (ansMatch != null) {
                currentAnswer = ansMatch.groupValues[1].trim()
                continue
            }

            // Check if line is an explanation
            val expMatch = explanationRegex.matchEntire(line)
            if (expMatch != null) {
                currentExplanation.append(expMatch.groupValues[1])
                parsingExplanation = true
                continue
            }

            // Check if line is an option with prefix (A., B., (A), - A)
            var optMatch = optionRegex.matchEntire(line)
            if (optMatch == null) optMatch = altOptionRegex.matchEntire(line)

            if (optMatch != null && !parsingExplanation) {
                currentOptions.add(optMatch.groupValues[1].trim())
                continue
            }

            // Check if it's an inline option line (e.g. A) Opt1 B) Opt2 )
            if (!parsingExplanation && currentOptions.isEmpty() && (line.contains("A)") || line.contains("A."))) {
                processLineForInlineOptions(line)
                continue
            }

            // Check for standalone answer number/letter if we have options but no answer yet
            // Format 5: standalone number '2'
            if (!parsingExplanation && currentOptions.isNotEmpty() && currentAnswer.isBlank() && standaloneAnswerRegex.matches(line)) {
                // To avoid confusing a standalone '1' with a bullet point, we check context
                currentAnswer = line.trim()
                continue
            }

            // Bullet option fallback if we are expecting options and haven't hit explanation
            val bullMatch = bulletOptionRegex.matchEntire(line)
            if (bullMatch != null && !parsingExplanation && currentQuestionText.isNotBlank()) {
                currentOptions.add(bullMatch.groupValues[1].trim())
                continue
            }

            // Naked options (Format 7 & 8): Just text, no prefix, no bullet
            // Only consider it an option if we have a question text, we aren't parsing explanation,
            // and we have less than 4 options (to prevent swallowing text incorrectly)
            if (!parsingExplanation && currentQuestionText.isNotBlank() && currentOptions.size < 4 && !line.startsWith("?") && line.length < 100) {
                // Wait for the first naked option to be captured, then capture the rest until 4
                // A naked option line usually doesn't have much punctuation
                if (!line.contains("?") && !line.contains(":") && !line.contains("Explanation", ignoreCase = true)) {
                    currentOptions.add(line)
                    continue
                }
            }


            // If we're parsing explanation, append to it
            if (parsingExplanation) {
                currentExplanation.append("\n").append(line)
            }
            // If we haven't found options yet, maybe it's a multi-line question text
            else if (currentOptions.isEmpty() && currentQuestionText.isNotBlank()) {
                currentQuestionText.append("\n").append(line)
            }
            // If we have options, maybe it's a multi-line option? (Less common, but possible)
            else if (currentOptions.isNotEmpty() && !parsingExplanation) {
                val lastIdx = currentOptions.lastIndex
                currentOptions[lastIdx] = currentOptions[lastIdx] + "\n" + line
            }
            // Otherwise, if no question started, treat as start of new question implicitly
            else if (currentQuestionText.isEmpty()) {
                currentQuestionText.append(line)
            }
        }

        // Save the last question
        saveQuestion()

        return questions
    }

    private fun mapIndexToLetter(index: Int): String {
        return when (index) {
            0 -> "A"
            1 -> "B"
            2 -> "C"
            3 -> "D"
            else -> "A"
        }
    }

    private fun cleanAnswer(rawAns: String): String {
        val cleaned = rawAns.uppercase().replace(Regex("[^A-D1-4अबसद]"), "").take(1)
        return when (cleaned) {
            "1", "अ" -> "A"
            "2", "ब" -> "B"
            "3", "स" -> "C"
            "4", "द" -> "D"
            "A", "B", "C", "D" -> cleaned
            else -> if (rawAns.isNotBlank()) "A" else "" // Default fallback or keep empty
        }
    }
}
