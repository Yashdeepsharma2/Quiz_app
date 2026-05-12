package com.studypur.quizx.content.viewer

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt binding for [DownloadProvider]. Lives in `:feature:content`
 * because the implementation depends on Media3 types that this
 * module owns; binding from `:app` would force `:app` to know about
 * Media3 internals.
 *
 * Single binding: every consumer that injects [DownloadProvider]
 * gets the same `[DefaultDownloadProvider]` instance, which holds
 * the process-wide Media3 cache + download-manager.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadModule {

    @Binds
    @Singleton
    abstract fun bindDownloadProvider(impl: DefaultDownloadProvider): DownloadProvider
}
