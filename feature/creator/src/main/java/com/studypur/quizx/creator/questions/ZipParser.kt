package com.studypur.quizx.creator.questions

import android.content.Context
import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import com.studypur.quizx.common.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

object ZipParser {

    /**
     * Extracts a ZIP file, uploads images to Firebase Storage, parses text/JSON files,
     * and returns a list of questions with their respective image URLs.
     */
    suspend fun parseZipAndUploadImages(context: Context, zipUri: Uri, testId: String): List<ParsedQuestion> = withContext(Dispatchers.IO) {
        val questions = mutableListOf<ParsedQuestion>()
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
                    val bytes = zis.readBytes()

                    when {
                        fileName.endsWith(".txt") || fileName.endsWith(".json") || fileName.endsWith(".csv") -> {
                            // Extract text
                            parsedText += "\n" + String(bytes)
                        }
                        fileName.endsWith(".png") || fileName.endsWith(".jpg") || fileName.endsWith(".jpeg") -> {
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

        // Upload images to Firebase Storage and get URLs
        val storageRef = FirebaseStorage.getInstance().reference.child("question_images/$testId")
        val uploadedImageUrls = mutableMapOf<String, String>()

        for ((fileName, bytes) in imageMap) {
            val imageRef = storageRef.child("${UUID.randomUUID()}_$fileName")
            try {
                imageRef.putBytes(bytes).await()
                val downloadUrl = imageRef.downloadUrl.await().toString()
                uploadedImageUrls[fileName] = downloadUrl
            } catch (e: Exception) {
                Logger.w("ZipParser", "image upload failed; skipping entry", e)
            }
        }

        // Parse the accumulated text
        val baseQuestions = QuestionParser.parseBulkText(parsedText)

        // Attempt to link image URLs to questions.
        // If a question's text or explanation contains the filename, link it.
        for (q in baseQuestions) {
            var imageUrl = ""
            for ((fileName, url) in uploadedImageUrls) {
                if (q.questionText.contains(fileName) || q.explanation.contains(fileName)) {
                    imageUrl = url
                    break
                }
            }
            questions.add(q.copy(imageUrl = imageUrl))
        }

        questions
    }
}
