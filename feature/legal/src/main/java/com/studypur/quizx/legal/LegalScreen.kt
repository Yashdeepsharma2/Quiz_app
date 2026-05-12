package com.studypur.quizx.legal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * One legal-style screen used by Privacy, ToS, and Refund Policy. Avoids
 * duplicating layout / typography across three pages.
 *
 * Each [LegalSection] is a heading + body pair. Bodies are plain strings;
 * each line that starts with `- ` becomes a bullet. Anything else is prose.
 *
 * Why hand-rolled instead of a Markdown library: the legal text we ship is
 * intentionally narrow in formatting needs (heading + paragraphs + bullets),
 * and a Markdown dep would add ~200 KB to the APK for trivial gain.
 */
data class LegalSection(val heading: String, val body: String)

@Composable
fun LegalScreen(title: String, lastUpdated: String, sections: List<LegalSection>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Last updated: $lastUpdated",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }

        items(sections) { section ->
            SectionBlock(section)
        }

        item {
            Spacer(Modifier.height(24.dp))
            Text(
                text = "If you have questions, contact support@studypur.com.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SectionBlock(section: LegalSection) {
    Text(
        text = section.heading,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(4.dp))
    section.body.lines()
        .map { it.trimEnd() }
        .filter { it.isNotEmpty() }
        .forEach { line ->
            if (line.startsWith("- ")) {
                Text(
                    text = "•  ${line.removePrefix("- ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
                )
            } else {
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            }
        }
    Spacer(Modifier.height(8.dp))
}
