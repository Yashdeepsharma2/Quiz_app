package com.studypur.quizx.creator.questions

import android.content.Context
import android.net.Uri
import com.studypur.quizx.media.MediaApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.zip.ZipInputStream

object ZipParser {

    /**
     * Extracts a ZIP file, routes referenced images to Cloudinary, parses text/JSON files,
     * and returns a list of questions with their respective image URLs.
     */
    suspend fun parseZipAndUploadImages(context: Context, zipUri: Uri, testId: String): List<ParsedQuestion> = withContext(Dispatchers.IO) {
        var remaining = 24 * 1024 * 1024
        var parsedText = ""
        val imageMap = mutableMapOf<String, ByteArray>() // Map filename to byte array

        val inputStream: InputStream? = context.contentResolver.openInputStream(zipUri)
        if (inputStream == null) {
            throw Exception("Could not read the ZIP file.")
        }

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val fileName = entry.name
                    val bytes = MediaApi.readBounded(zis, minOf(remaining, MediaApi.MAX_BYTES))
                    remaining -= bytes.size

                    when {
                        fileName.endsWith(".txt") || fileName.endsWith(".json") || fileName.endsWith(".csv") -> {
                            // Extract text
                            parsedText += "\n" + String(bytes)
                        }
                        fileName.endsWith(".png") || fileName.endsWith(".jpg") || fileName.endsWith(".jpeg") || fileName.endsWith(".webp") -> {
                            // Extract image
                            // Extract just the filename without path if it was inside a folder in the zip
                            val cleanName = fileName.substringAfterLast("/")
                            imageMap[cleanName] = bytes
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        // One filename may appear in multiple roles. Never reuse a solution URL publicly.
        val uploaded = mutableMapOf<Pair<String, String>, String>()
        suspend fun resolve(text: String, kind: String, fallback: String): String {
            val name = imageMap.keys.filter { text.contains(it) }.maxByOrNull { it.length } ?: return fallback
            val key = kind to name
            return uploaded[key] ?: MediaApi.upload(imageMap.getValue(name), kind, testId).also { uploaded[key] = it }
        }
        QuestionParser.parseBulkText(parsedText).map { q ->
            q.copy(
                imageUrl = resolve(q.questionText, "question", q.imageUrl),
                optionAImageUrl = resolve(q.optionA, "optionA", q.optionAImageUrl),
                optionBImageUrl = resolve(q.optionB, "optionB", q.optionBImageUrl),
                optionCImageUrl = resolve(q.optionC, "optionC", q.optionCImageUrl),
                optionDImageUrl = resolve(q.optionD, "optionD", q.optionDImageUrl),
                explanationImage = resolve(q.explanation, "explanation", q.explanationImage)
            )
        }
    }
}
