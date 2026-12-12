package com.studypur.quizx.content.viewer

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DownloadManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lazy-initialized Media3 [DownloadManager] + download [Cache] singleton.
 *
 * Hilt-injected so feature modules can `@Inject DownloadProvider`
 * directly instead of casting `context.applicationContext`. The
 * facade on `QuizXApplication` is kept as a transitional layer so
 * legacy `context.applicationContext as DownloadProvider` call sites
 * keep working — that cast resolves to the Application instance,
 * which delegates to this Hilt-managed singleton.
 *
 * `@Singleton` ensures a single Cache per process; multiple
 * SimpleCache instances over the same directory crash with
 * "Another SimpleCache instance uses the folder".
 */
@Singleton
class DefaultDownloadProvider @Inject constructor(
    @ApplicationContext private val applicationContext: Context
) : DownloadProvider {

    // `by lazy` guarantees thread-safe one-time init AND eliminates
    // the nullable-with-`!!` dance the original code used. The
    // database provider is shared between the cache (uses it for
    // index storage) and the manager (uses it for download metadata).
    private val databaseProvider: StandaloneDatabaseProvider by lazy {
        StandaloneDatabaseProvider(applicationContext)
    }

    private val cachedDownloadCache: Cache by lazy {
        val cacheDirectory = File(applicationContext.filesDir, "downloads")
        SimpleCache(
            cacheDirectory,
            NoOpCacheEvictor(),
            databaseProvider
        )
    }

    private val cachedDownloadManager: DownloadManager by lazy {
        val executor = Executors.newFixedThreadPool(1)
        DownloadManager(
            applicationContext,
            databaseProvider,
            cachedDownloadCache,
            DefaultHttpDataSource.Factory(),
            executor
        )
    }

    override fun getDownloadCache(): Cache = cachedDownloadCache
    override fun getDownloadManager(): DownloadManager = cachedDownloadManager
}
