// :common — shared utilities with no Firebase / Compose / Hilt deps.
//
// Holds the truly-pure cross-cutting helpers: AppScope, NetworkUtils,
// SecurePrefs, plus AppConfig + PaymentConfig (constants + version
// stamps consumed by features that don't otherwise need :app).
// Firebase-coupled helpers (Logger, Analytics) live in :core-firebase;
// UI helpers in :core-ui.
//
// Convention plugin handles compileSdk/minSdk/Java17/Kotlin17.

import java.io.FileInputStream
import java.util.Properties

// Mirror :app's version-properties read so AppConfig.versionName /
// versionCode resolve from a single source of truth (the root
// version.properties file). Keeps :common reusable in libraries that
// should be releasable independently if we ever split the artifact.
val versionProps = Properties().apply {
    val f = rootProject.file("version.properties")
    if (f.exists()) load(FileInputStream(f))
}
val appMajor = versionProps.getProperty("major", "1").toInt()
val appMinor = versionProps.getProperty("minor", "0").toInt()
val appPatch = versionProps.getProperty("patch", "0").toInt()
val appBuildOffset = versionProps.getProperty("buildOffset", "0").toInt()
val derivedVersionName = "$appMajor.$appMinor.$appPatch"
val derivedVersionCode =
    (appMajor - 1) * 1_000_000 + appMinor * 10_000 + appPatch * 100 + appBuildOffset + 1

plugins {
    id("quizx.android.library")
}

android {
    namespace = "com.studypur.quizx.common"

    defaultConfig {
        buildConfigField("String", "APP_VERSION_NAME", "\"$derivedVersionName\"")
        buildConfigField("int", "APP_VERSION_CODE", "$derivedVersionCode")
    }

    buildFeatures {
        // AppConfig reads BuildConfig.APP_VERSION_NAME/CODE.
        buildConfig = true
    }
}

dependencies {
    // Coroutines for AppScope.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("androidx.core:core-ktx:1.12.0")
    // EncryptedSharedPreferences for SecurePrefs.
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
