package com.studypur.quizx.creator.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

@Composable
fun RichTextDisplay(
    text: String,
    modifier: Modifier = Modifier
) {
    if (text.isBlank()) return

    val annotatedText = buildAnnotatedString {
        var currentIndex = 0
        val boldRegex = Regex("\\*\\*(.*?)\\*\\*")
        val italicRegex = Regex("_(.*?)_")
        // Basic match for inline image tags like [img=url]
        val imgRegex = Regex("\\[img=(.*?)\\]")

        // In a full implementation, we'd loop through and apply multiple styles
        // correctly handling overlaps. For this simple viewer, we'll do a naive parse.
        // As a simplified fallback for this component, we just render raw strings
        // for image placeholders and apply bold directly if matched simply.

        // Real robust parsing involves an AST, but we do basic sequential regex matching here.
        val tokens = splitByFormatting(text)

        for (token in tokens) {
            when {
                token.startsWith("**") && token.endsWith("**") -> {
                    withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(token.removeSurrounding("**"))
                    }
                }
                token.startsWith("_") && token.endsWith("_") -> {
                    withStyle(style = SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(token.removeSurrounding("_"))
                    }
                }
                token.startsWith("[img=") && token.endsWith("]") -> {
                    val url = token.removePrefix("[img=").removeSuffix("]")
                    withStyle(style = SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                        append(" [Image: $url] ")
                    }
                }
                token.startsWith("$\$") && token.endsWith("$$") -> {
                    val math = token.removeSurrounding("$$")
                    withStyle(style = SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)) {
                        append(" [Math: $math] ")
                    }
                }
                else -> {
                    append(token)
                }
            }
        }
    }

    Text(
        text = annotatedText,
        modifier = modifier.padding(vertical = 4.dp),
        style = MaterialTheme.typography.bodyLarge
    )
}

/**
 * Super naive tokenizer that splits by common Markdown-like tokens.
 */
private fun splitByFormatting(text: String): List<String> {
    val regex = Regex("(\\*\\*.*?\\*\\*|_[^_]+_|\\[img=.*?\\]|\\$\\$.*?\\$\\$)")
    val matches = regex.findAll(text)

    val result = mutableListOf<String>()
    var lastIndex = 0

    for (match in matches) {
        if (match.range.first > lastIndex) {
            result.add(text.substring(lastIndex, match.range.first))
        }
        result.add(match.value)
        lastIndex = match.range.last + 1
    }

    if (lastIndex < text.length) {
        result.add(text.substring(lastIndex))
    }

    return result
}
