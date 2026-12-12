package com.studypur.quizx.creator.questions

import org.junit.Test

class StrictQuestionParserTest {
    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/question_parser/$name")).readText(Charsets.UTF_8)
    @Test fun goldenNumbered() {
        val r = StrictQuestionParser.parse(fixture("numbered.txt"))
        check(r.errors.isEmpty() && r.items.single().answer == "B" && r.items.single().options[1] == "New Delhi")
        check(r.items.single().explanation == "New Delhi is the capital.")
    }
    @Test fun goldenCheckmarkUnicode() {
        val r = StrictQuestionParser.parse(fixture("checkmark.txt").replace("\n", "\r\n"))
        check(r.errors.isEmpty() && r.items.single().answer == "B" && r.items.single().options[1] == "20")
        check(r.items.single().text.contains("संख्या"))
    }
    @Test fun malformedNeverDefaultsToAnswerA() {
        val r = StrictQuestionParser.parse("1. Test\nA. one\nB. two\nAnswer: bogus")
        check(r.items.isEmpty() && r.errors.any { it.field == "answer" && it.code == "INVALID_ANSWER" && it.line == 1 })
        check(StrictQuestionParser.parse("[{ malformed }").items.isEmpty())
    }
    @Test fun rejectsGapsConflictsAndUnsafeContent() {
        for (input in listOf("1. Q\nA. one\nC. two\nAnswer: A", "1. Q\nA. one ✅\nB. two\nAnswer: B", "1. <script>\nA. one\nB. two\nAnswer: A", "1. Q\nA. https://example.test\nB. two\nAnswer: A")) {
            val r = StrictQuestionParser.parse(input); check(r.items.isEmpty() && r.errors.isNotEmpty())
        }
    }
    @Test fun diagnosticsAndMixedItems() {
        val r = StrictQuestionParser.parse("1. Valid\nA. हाँ\nB. नहीं\nAnswer: A\n2. Bad\nA. only\nAnswer: A")
        check(r.items.size == 1 && r.errors.any { it.item == 2 && it.field == "options" && it.line == 5 })
        check(StrictQuestionParser.parse("x".repeat(200_001)).errors.single().code == "INPUT_TOO_LARGE")
        check(StrictQuestionParser.parse("1. Q\nA. one\\) x\nB. two\nAnswer: A").items.single().options[0] == "one\\) x")
    }
}
