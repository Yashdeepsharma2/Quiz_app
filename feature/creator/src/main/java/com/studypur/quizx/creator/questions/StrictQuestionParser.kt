package com.studypur.quizx.creator.questions

/** Unwired preview parser. No persistence, network access, rendering, or generated IDs. */
object StrictQuestionParser {
    data class Item(val text: String, val options: List<String>, val answer: String, val explanation: String)
    data class Diagnostic(val item: Int, val field: String, val line: Int, val code: String)
    data class Result(val items: List<Item>, val errors: List<Diagnostic>)
    private const val MAX_INPUT = 200_000 // Defensive limits, not claims of reference parity.
    private const val MAX_LINE = 4_000
    private val start = Regex("^(?:Q\\s*\\d+|Question\\s*\\d+|\\d+|प्रश्न\\s*\\d+)[.:)]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val option = Regex("^([A-D])[.)]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val answer = Regex("^(?:Answer|Ans|Correct Answer|उत्तर)\\s*[:-]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val explanation = Regex("^(?:Explanation|Exp|व्याख्या)\\s*[:-]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val unsafe = Regex("(?i)(<|>|\\[img\\s*=|https?://|file:|content:|javascript:|\\$\\$)")

    fun parse(input: String): Result {
        if (input.length > MAX_INPUT) return Result(emptyList(), listOf(Diagnostic(0, "input", 1, "INPUT_TOO_LARGE")))
        if (input.isBlank()) return Result(emptyList(), emptyList())
        val errors = mutableListOf<Diagnostic>()
        val items = mutableListOf<Item>()
        var number = 0
        var firstLine = 1
        var text = ""
        var opts = mutableListOf<String>()
        var selected: String? = null
        var expl = ""
        var explainSeen = false
        var marked: String? = null
        var invalid = false
        fun fail(field: String, line: Int, code: String) {
            errors += Diagnostic(number, field, line, code)
            invalid = true
        }
        fun finish() {
            if (number == 0) return
            if (text.isBlank()) fail("question", firstLine, "REQUIRED")
            if (opts.size !in 2..4) fail("options", firstLine, "OPTION_COUNT")
            if (selected != null && marked != null && selected != marked) fail("answer", firstLine, "CONFLICTING_ANSWER")
            val result = selected ?: marked
            if (result == null || result !in listOf("A", "B", "C", "D") || result[0] - 'A' !in opts.indices)
                fail("answer", firstLine, "INVALID_ANSWER")
            if (!invalid) items += Item(text, opts.toList(), result!!, expl)
        }
        input.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEachIndexed { index, raw ->
            val lineNo = index + 1
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            if (line.length > MAX_LINE) { fail("input", lineNo, "LINE_TOO_LARGE"); return@forEachIndexed }
            val q = start.matchEntire(line)
            if (q != null) {
                finish(); number++; firstLine = lineNo; text = q.groupValues[1].trim(); opts = mutableListOf()
                selected = null; expl = ""; explainSeen = false; marked = null; invalid = false
                if (unsafe.containsMatchIn(text)) fail("question", lineNo, "UNSUPPORTED_CONTENT")
                return@forEachIndexed
            }
            if (number == 0) { fail("input", lineNo, "EXPECTED_QUESTION"); return@forEachIndexed }
            val o = option.matchEntire(line)
            val a = answer.matchEntire(line)
            val e = explanation.matchEntire(line)
            when {
                o != null -> {
                    val label = o.groupValues[1].uppercase()
                    if (selected != null || explainSeen || label != ('A' + opts.size).toString() || opts.size >= 4) {
                        fail("options", lineNo, "OPTION_ORDER"); return@forEachIndexed
                    }
                    var value = o.groupValues[2].trim()
                    if (value.endsWith("✅")) {
                        if (marked != null) fail("answer", lineNo, "MULTIPLE_ANSWERS")
                        marked = label; value = value.removeSuffix("✅").trim()
                    }
                    if (value.isBlank()) fail("options", lineNo, "REQUIRED")
                    if (Regex("(?:^|\\s)[A-D][.)]\\s+").containsMatchIn(value)) fail("options", lineNo, "UNSUPPORTED_INLINE_OPTIONS")
                    if (unsafe.containsMatchIn(value)) fail("options", lineNo, "UNSUPPORTED_CONTENT")
                    opts.add(value)
                }
                a != null -> {
                    if (selected != null || explainSeen) fail("answer", lineNo, "DUPLICATE_OR_MISPLACED")
                    selected = a.groupValues[1].trim().uppercase()
                }
                e != null -> {
                    if (explainSeen) fail("explanation", lineNo, "DUPLICATE")
                    expl = e.groupValues[1].trim(); explainSeen = true
                    if (unsafe.containsMatchIn(expl)) fail("explanation", lineNo, "UNSUPPORTED_CONTENT")
                }
                else -> fail("input", lineNo, "UNSUPPORTED_LINE")
            }
        }
        finish()
        return Result(items, errors)
    }
}
