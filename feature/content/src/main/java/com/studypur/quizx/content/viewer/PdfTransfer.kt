package com.studypur.quizx.content.viewer

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.studypur.quizx.creator.content.DrivePdf
import java.io.DataInputStream
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await

/** Runs on IO. Never cache a Drive login, quota or confirmation HTML page as a PDF. */
internal suspend fun fetchPdf(contentId: String, source: String, destination: File) {
    val url = if (source == DrivePdf.MARKER) {
        val doc = FirebaseFirestore.getInstance().collection("drivePdfs").document(contentId)
            .get(Source.SERVER).await()
        requireNotNull(DrivePdf.downloadUrl(doc.getString("url")))
    } else {
        // Existing content can still reference a direct HTTPS PDF.
        DrivePdf.downloadUrl(source) ?: source
    }
    val target = URL(url)
    require(target.protocol == "https" && target.userInfo == null)
    val connection = target.openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 45_000
        check(connection.responseCode == 200)
        val length = connection.contentLengthLong
        val maxBytes = 100L * 1024 * 1024
        check(length <= maxBytes)
        DataInputStream(connection.inputStream.buffered()).use { input ->
            val header = ByteArray(5)
            input.readFully(header)
            check(header.contentEquals("%PDF-".toByteArray()))
            destination.outputStream().buffered().use { output ->
                output.write(header)
                var total = header.size.toLong()
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= maxBytes)
                    output.write(buffer, 0, count)
                }
                check(length < 0 || length == total)
            }
        }
    } finally {
        connection.disconnect()
    }
}
