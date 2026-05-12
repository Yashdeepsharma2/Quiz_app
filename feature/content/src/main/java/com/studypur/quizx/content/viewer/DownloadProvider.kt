package com.studypur.quizx.content.viewer

import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.DownloadManager

/**
 * Bridge interface implemented by [com.studypur.quizx.app.QuizXApplication]
 * (in `:app`) so the secure-video-player + download-service code in
 * `:feature:content` can reach the singleton Media3 [DownloadManager]
 * and download [Cache] without depending on `:app`.
 *
 * The cache + manager live on the Application because Media3
 * requires their lifecycle to be process-scoped, not Activity- or
 * VM-scoped. Resolve via `context.applicationContext as DownloadProvider`.
 */
interface DownloadProvider {
    fun getDownloadCache(): Cache
    fun getDownloadManager(): DownloadManager
}
