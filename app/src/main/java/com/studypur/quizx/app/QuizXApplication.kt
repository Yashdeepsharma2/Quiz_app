package com.studypur.quizx.app

import android.app.Application
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.DownloadManager
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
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
        FirebaseApp.initializeApp(this)
        val firebaseAppCheck = FirebaseAppCheck.getInstance()
        firebaseAppCheck.installAppCheckProviderFactory(
            PlayIntegrityAppCheckProviderFactory.getInstance()
        )
    }

    override fun getDownloadCache(): Cache = downloadProvider.getDownloadCache()

    override fun getDownloadManager(): DownloadManager = downloadProvider.getDownloadManager()
}
