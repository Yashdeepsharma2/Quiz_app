package com.studypur.quizx.creator.questions

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuestionParserTest {

    @Test fun `parses JSON array with options + correctIndex`() {
        val json = """
            [
              {
                "question": "What is 2+2?",
                "options": ["3", "4", "5", "6"],
                "correctIndex": 1,
                "explanation": "Basic arithmetic."
              }
            ]
        """.trimIndent()

        val parsed = QuestionParser.parseBulkText(json)
        assertThat(parsed).hasSize(1)
        val q = parsed.first()
        assertThat(q.questionText).isEqualTo("What is 2+2?")
        assertThat(q.optionA).isEqualTo("3")
        assertThat(q.optionB).isEqualTo("4")
        assertThat(q.optionC).isEqualTo("5")
        assertThat(q.optionD).isEqualTo("6")
        assertThat(q.correctAnswer).isEqualTo("B")
        assertThat(q.explanation).isEqualTo("Basic arithmetic.")
    }

    @Test fun `JSON answer alphabetic letter is honoured`() {
        val json = """[{"question":"Q","options":["a","b","c","d"],"answer":"C"}]"""
        val parsed = QuestionParser.parseBulkText(json)
        assertThat(parsed.single().correctAnswer).isEqualTo("C")
    }

    @Test fun `parses numbered text format with explicit Answer line`() {
        val text = """
            1. What is the capital of India?
            A. Mumbai
            B. New Delhi
            C. Kolkata
            D. Chennai
            Answer: B
            Explanation: New Delhi is the capital.
        """.trimIndent()

        val parsed = QuestionParser.parseBulkText(text)
        assertThat(parsed).hasSize(1)
        val q = parsed.single()
        assertThat(q.questionText).contains("capital of India")
        assertThat(q.optionB).isEqualTo("New Delhi")
        assertThat(q.correctAnswer).isEqualTo("B")
        assertThat(q.explanation).contains("New Delhi is the capital")
    }

    @Test fun `parses checkmark-marked option as correct answer`() {
        val text = """
            Q1. Pick the largest.
            A. 10
            B. 20 ✅
            C. 5
            D. 15
        """.trimIndent()
        val parsed = QuestionParser.parseBulkText(text)
        assertThat(parsed.single().correctAnswer).isEqualTo("B")
        // Checkmark must be stripped from the option text.
        assertThat(parsed.single().optionB).isEqualTo("20")
    }

    @Test fun `parses multiple consecutive questions`() {
        val text = """
            1. Q one
            A. a1
            B. b1
            Answer: A

            2. Q two
            A. a2
            B. b2
            Answer: B
        """.trimIndent()
        val parsed = QuestionParser.parseBulkText(text)
        assertThat(parsed).hasSize(2)
        assertThat(parsed[0].correctAnswer).isEqualTo("A")
        assertThat(parsed[1].correctAnswer).isEqualTo("B")
    }

    @Test fun `applies default marks and negative marks`() {
        val text = """
            1. Q
            A. a
            B. b
            Answer: A
        """.trimIndent()
        val parsed = QuestionParser.parseBulkText(text, defaultMarks = 2.0, defaultNegative = 0.5)
        val q = parsed.single()
        assertThat(q.marks).isEqualTo(2.0)
        assertThat(q.negativeMarks).isEqualTo(0.5)
    }

    @Test fun `empty input returns empty list`() {
        assertThat(QuestionParser.parseBulkText("")).isEmpty()
    }

    @Test fun `ParsedQuestion split into public and private payloads`() {
        val parsed = ParsedQuestion(
            questionId = "q1",
            testId = "t1",
            questionText = "Q",
            optionA = "a", optionB = "b", optionC = "c", optionD = "d",
            correctAnswer = "C",
            explanation = "because c"
        )
        val pub = parsed.toPublic()
        val priv = parsed.toPrivate()

        // Public must NOT contain the answer key.
        assertThat(pub.questionText).isEqualTo("Q")
        assertThat(pub).isInstanceOf(Question::class.java)

        // Private must contain only the secret fields plus identifiers.
        assertThat(priv.correctAnswer).isEqualTo("C")
        assertThat(priv.explanation).isEqualTo("because c")
        assertThat(priv.questionId).isEqualTo("q1")
        assertThat(priv.testId).isEqualTo("t1")
    }
}
