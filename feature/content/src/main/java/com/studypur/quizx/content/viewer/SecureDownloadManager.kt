package com.studypur.quizx.content.viewer

import android.content.Context
import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.studypur.quizx.common.Logger

import java.io.File
import java.io.FileOutputStream
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SecureDownloadManager {

    fun downloadVideo(context: Context, videoUrl: String, contentId: String) {
        val application = context.applicationContext as DownloadProvider
        val downloadManager = application.getDownloadManager()

        val downloadRequest = DownloadRequest.Builder(contentId, Uri.parse(videoUrl)).build()
        DownloadService.sendAddDownload(
            context,
            VideoDownloadService::class.java,
            downloadRequest,
            false
        )
    }

    fun isDownloaded(context: Context, contentId: String): Boolean {
        val application = context.applicationContext as DownloadProvider
        val downloadManager = application.getDownloadManager()
        val downloadIndex = downloadManager.downloadIndex

        try {
            val cursor = downloadIndex.getDownload(contentId)
            return cursor?.state == Download.STATE_COMPLETED
        } catch (e: Exception) {
            Logger.w("SecureDownloadMgr", "isDownloaded check failed (treating as not downloaded)", e)
            return false
        }
    }

    suspend fun downloadPdf(context: Context, pdfUrl: String, contentId: String): File? {
        return withContext(Dispatchers.IO) {
            try {
                val directory = File(context.filesDir, "secure_pdfs")
                if (!directory.exists()) {
                    directory.mkdirs()
                }
                val pdfFile = File(directory, "$contentId.pdf")

                if (!pdfFile.exists()) {
                    URL(pdfUrl).openStream().use { input ->
                        FileOutputStream(pdfFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                pdfFile
            } catch (e: Exception) {
                com.studypur.quizx.common.Logger.e("SecureDownload", "download failed", e)
                null
            }
        }
    }

    fun isPdfDownloaded(context: Context, contentId: String): Boolean {
        val directory = File(context.filesDir, "secure_pdfs")
        val pdfFile = File(directory, "$contentId.pdf")
        return pdfFile.exists()
    }

    fun getDownloadedPdf(context: Context, contentId: String): File? {
        val directory = File(context.filesDir, "secure_pdfs")
        val pdfFile = File(directory, "$contentId.pdf")
        return if (pdfFile.exists()) pdfFile else null
    }

    /**
     * Returns the contentIds of every video that's been COMPLETED via
     * [downloadVideo]. Built by scanning the ExoPlayer DownloadIndex —
     * the same source `isDownloaded` queries — so it's consistent with
     * the per-content checks elsewhere in the app.
     *
     * Errors are swallowed and an empty list returned, mirroring
     * [isDownloaded]'s defensive behaviour. The MyDownloads screen
     * surfaces "no downloads yet" rather than crashing on an empty result.
     */
    fun listDownloadedVideos(context: Context): List<DownloadedVideo> {
        val application = context.applicationContext as DownloadProvider
        val downloadManager = application.getDownloadManager()
        return try {
            val cursor = downloadManager.downloadIndex.getDownloads(Download.STATE_COMPLETED)
            val out = mutableListOf<DownloadedVideo>()
            while (cursor.moveToNext()) {
                val d = cursor.download
                out += DownloadedVideo(
                    contentId = d.request.id,
                    bytesDownloaded = d.bytesDownloaded
                )
            }
            cursor.close()
            out
        } catch (e: Exception) {
            Logger.w("SecureDownloadMgr", "listDownloadedVideos failed", e)
            emptyList()
        }
    }

    /** Returns the contentIds of every PDF saved by [downloadPdf]. */
    fun listDownloadedPdfs(context: Context): List<DownloadedPdf> {
        val directory = File(context.filesDir, "secure_pdfs")
        if (!directory.exists()) return emptyList()
        return directory.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".pdf") }
            .map {
                DownloadedPdf(
                    contentId = it.nameWithoutExtension,
                    bytesOnDisk = it.length()
                )
            }
    }

    /** Removes a downloaded video by contentId. */
    fun deleteVideoDownload(context: Context, contentId: String) {
        DownloadService.sendRemoveDownload(
            context,
            VideoDownloadService::class.java,
            contentId,
            false
        )
    }

    /** Removes a downloaded PDF from disk. Returns true if a file was deleted. */
    fun deletePdfDownload(context: Context, contentId: String): Boolean {
        val directory = File(context.filesDir, "secure_pdfs")
        val pdfFile = File(directory, "$contentId.pdf")
        return pdfFile.exists() && pdfFile.delete()
    }
}

/**
 * Per-content metadata for a downloaded video. Kept slim — the screen
 * fetches the title / description from Firestore separately because
 * the DownloadRequest only stores the URL, not the human-readable name.
 */
data class DownloadedVideo(
    val contentId: String,
    val bytesDownloaded: Long
)

data class DownloadedPdf(
    val contentId: String,
    val bytesOnDisk: Long
)
