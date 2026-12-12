package com.studypur.quizx.content.viewer

import android.content.Context
import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.studypur.quizx.common.Logger

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SecureDownloadManager {
    private fun account(context: Context): String {
        val uid = com.studypur.quizx.auth.session.GetSession.getUserId(context) ?: return "signed-out"
        return java.util.UUID.nameUUIDFromBytes(uid.toByteArray()).toString()
    }

    private fun videoId(context: Context, contentId: String) = "${account(context)}:$contentId"


    fun downloadVideo(context: Context, videoUrl: String, contentId: String) {
        val application = context.applicationContext as DownloadProvider
        val downloadManager = application.getDownloadManager()

        val downloadRequest = DownloadRequest.Builder(videoId(context, contentId), Uri.parse(videoUrl)).build()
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
            val cursor = downloadIndex.getDownload(videoId(context, contentId))
            return cursor?.state == Download.STATE_COMPLETED
        } catch (e: Exception) {
            Logger.w("SecureDownloadMgr", "isDownloaded check failed (treating as not downloaded)", e)
            return false
        }
    }

    suspend fun downloadPdf(context: Context, pdfUrl: String, contentId: String): File? {
        return withContext(Dispatchers.IO) {
            try {
                val directory = File(context.filesDir, "secure_pdfs/${account(context)}")
                if (!directory.exists()) {
                    directory.mkdirs()
                }
                val pdfFile = File(directory, "$contentId.pdf")

                if (!pdfFile.exists()) {
                    val partial = File.createTempFile("download_", ".part", directory)
                    try {
                        fetchPdf(contentId, pdfUrl, partial)
                        check(partial.renameTo(pdfFile))
                    } finally {
                        partial.delete()
                    }
                }
                pdfFile
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    fun isPdfDownloaded(context: Context, contentId: String): Boolean {
        val directory = File(context.filesDir, "secure_pdfs/${account(context)}")
        val pdfFile = File(directory, "$contentId.pdf")
        return pdfFile.exists()
    }

    fun getDownloadedPdf(context: Context, contentId: String): File? {
        val directory = File(context.filesDir, "secure_pdfs/${account(context)}")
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
            val prefix = "${account(context)}:"
            while (cursor.moveToNext()) {
                val d = cursor.download
                if (!d.request.id.startsWith(prefix)) continue
                out += DownloadedVideo(
                    contentId = d.request.id.removePrefix(prefix),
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
        val directory = File(context.filesDir, "secure_pdfs/${account(context)}")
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
            videoId(context, contentId),
            false
        )
    }

    /** Removes a downloaded PDF from disk. Returns true if a file was deleted. */
    fun deletePdfDownload(context: Context, contentId: String): Boolean {
        val directory = File(context.filesDir, "secure_pdfs/${account(context)}")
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
