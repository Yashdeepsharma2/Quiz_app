package com.studypur.quizx.di

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.ktx.remoteConfigSettings
import com.google.firebase.storage.FirebaseStorage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Marks an [CoroutineScope] tied to the application's lifecycle. Inject this
 * for fire-and-forget work that must survive ViewModel/Activity destruction.
 * For UI-bound work, use `viewModelScope` instead.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance()

    @Provides
    @Singleton
    fun provideAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides
    @Singleton
    fun provideFunctions(): FirebaseFunctions = FirebaseFunctions.getInstance()

    @Provides
    @Singleton
    fun provideStorage(): FirebaseStorage = FirebaseStorage.getInstance()

    /**
     * Singleton FirebaseRemoteConfig with a 1-hour fetch interval in
     * release and a tight 1-minute interval in debug for fast iteration
     * on flag changes. Default values are seeded by
     * RemoteConfigRepository.initialize().
     */
    @Provides
    @Singleton
    fun provideRemoteConfig(): FirebaseRemoteConfig {
        val rc = FirebaseRemoteConfig.getInstance()
        rc.setConfigSettingsAsync(
            remoteConfigSettings {
                minimumFetchIntervalInSeconds =
                    if (com.studypur.quizx.config.AppConfig.isDebug) 60L else 3600L
            }
        )
        return rc
    }

    @Provides
    @Singleton
    @ApplicationScope
    fun provideAppCoroutineScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
