package com.studypur.quizx.app

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.DownloadManager
import com.studypur.quizx.content.viewer.DownloadProvider
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class QuizXApplication : Application(), DownloadProvider {

    /**
     * Hilt-injected so the actual cache + download-manager lifecycle
     * is owned by the DI graph, not by this Application class.
     * Application still implements [DownloadProvider] as a facade so
     * the legacy `context.applicationContext as DownloadProvider`
     * call sites in SecureDownloadManager / SecureVideoPlayer keep
     * working without each having to inject Hilt themselves.
     */
    @Inject lateinit var downloadProvider: DownloadProvider

    override fun onCreate() {
        super.onCreate()
        com.studypur.quizx.widget.WidgetStateCache.onChanged = { context ->
            com.studypur.quizx.widget.StreakWidgetProvider.requestUpdate(context)
        }
        configureFirebase(this)
    }

    @OptIn(UnstableApi::class)
    override fun getDownloadCache(): Cache = downloadProvider.getDownloadCache()

    @OptIn(UnstableApi::class)
    override fun getDownloadManager(): DownloadManager = downloadProvider.getDownloadManager()
}
