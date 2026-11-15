
import java.io.FileInputStream
import java.util.Properties

// ----- Versioning -----------------------------------------------------------
// Reads version.properties at the repo root. See that file for semantics.
// versionCode is derived so we never have to keep two numbers in sync.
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
    // Convention plugins from build-logic/. These pull in:
    //   - quizx.android.application: AGP application + Kotlin + targetSdk/compileSdk/Java17
    //   - quizx.android.compose: Compose BOM + Material3 + tooling
    //   - quizx.android.hilt: KSP + Hilt processor
    // App-specific plugins (Firebase services, Crashlytics, Perf,
    // Hilt-nav-compose) stay declared here because they're either
    // application-level or needed to wire navigation in MainActivity.
    id("quizx.android.application")
    id("quizx.android.compose")
    id("quizx.android.hilt")

    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("com.google.firebase.firebase-perf")
}

android {
    namespace = "com.studypur.quizx"

    defaultConfig {
        applicationId = "com.studypur.quizx"
        versionCode = derivedVersionCode
        versionName = derivedVersionName

        // versionName + versionCode are still applied to the actual
        // Android manifest above via `versionName = ...` / `versionCode = ...`.
        // The runtime-readable BuildConfig.APP_VERSION_NAME / CODE pair
        // moved to :common so AppConfig (which features import) is the
        // single facade. See common/build.gradle.kts.

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val properties = Properties()
        val localPropertiesFile = rootProject.file("local.properties")
        if (localPropertiesFile.exists()) {
            properties.load(FileInputStream(localPropertiesFile))
        }
        // NOTE: AI_API_KEY is intentionally NOT exposed via BuildConfig.
        // The Gemini key lives only in Cloud Functions runtime config; the
        // app calls `solveAIDoubt` and `generateAIQuestions` callables which
        // proxy to Gemini server-side.

        // RAZORPAY_KEY_ID is no longer exposed here — it moved to
        // :feature:payments which reads the same `local.properties`
        // entry into its own BuildConfig field.

        // NOTE: AGORA_APP_ID is intentionally NOT exposed via BuildConfig.
        // The App ID + a short-lived signed token both come from the
        // getAgoraToken Cloud Function. Anyone reverse-engineering the APK
        // now extracts no Agora credentials whatsoever.
    }

    buildFeatures {
        // Compose flag is set by quizx.android.compose; buildConfig is on
        // because we use BuildConfig.* for version + Razorpay constants.
        buildConfig = true
    }

    // Real signing config wired only when the keystore file is on
    // disk. CI builds (which only verify that R8 + ProGuard succeed)
    // skip it and fall back to the debug signing config — that's
    // enough for `assembleRelease` to produce an APK that proves
    // the release variant compiles and shrinks cleanly.
    val keystorePropertiesFile = rootProject.file("local.properties")
    val keystoreProperties = Properties().apply {
        if (keystorePropertiesFile.exists()) {
            load(FileInputStream(keystorePropertiesFile))
        }
    }
    val keystoreFileName = keystoreProperties.getProperty("KEYSTORE_FILE", "keystore.jks")
    val resolvedKeystoreFile = rootProject.file(keystoreFileName)
    val hasReleaseKeystore = resolvedKeystoreFile.exists() &&
        keystoreProperties.getProperty("KEYSTORE_PASSWORD", "").isNotBlank()

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = resolvedKeystoreFile
                storePassword = keystoreProperties.getProperty("KEYSTORE_PASSWORD", "")
                keyAlias = keystoreProperties.getProperty("KEY_ALIAS", "")
                keyPassword = keystoreProperties.getProperty("KEY_PASSWORD", "")
            }
        }
    }

    buildTypes {
        debug {
            // Don't pollute Crashlytics dashboards with debug crashes.
            // Devs still see crashes in Logcat / Android Studio.
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
        }
        release {
            // When the production keystore is present, sign for real;
            // otherwise reuse the debug signing config so the
            // assembleRelease task still produces an APK we can
            // smoke-test (CI verification path).
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Release crashes need the R8 mapping uploaded so Crashlytics
            // can deobfuscate stack traces.
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = true
            }
        }
    }
}

dependencies {
    // Compose BOM, Material3, Compose-tooling, and Hilt processor are all
    // contributed by the convention plugins above. Only app-specific
    // dependencies live here.

    implementation(project(":common")); implementation(project(":core-ui")); implementation(project(":core-firebase")); listOf(":data:user", ":data:batch", ":data:test", ":data:payment", ":data:gamification", ":data:engagement", ":data:realtime", ":data:cache", ":test-engine", ":feature:legal", ":feature:bookmarks", ":feature:notes", ":feature:battle", ":feature:live-quiz", ":feature:auth", ":feature:notifications", ":feature:profile", ":feature:payments", ":feature:purchases", ":feature:quiz", ":feature:content", ":feature:dashboard", ":feature:creator", ":feature:owner").forEach { implementation(project(it)) }; implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Hilt navigation-compose isn't part of the hilt convention plugin
    // because library/data modules don't need nav. The :app module does.
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Firebase. BoM 34.x dropped the deprecated KTX shim modules; we already
    // use the main module APIs (FirebaseFirestore.getInstance() style) so the
    // upgrade is no-code. https://firebase.google.com/support/release-notes/android
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-storage")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-perf")
    implementation("com.google.firebase:firebase-appcheck-playintegrity")

    // Play Services for Auth
    implementation("com.google.android.gms:play-services-auth:20.7.0")

    // Razorpay SDK → :feature:payments.
    // Room → :data:cache.
    // WorkManager → :feature:quiz (used only by SyncManager).

    // Gson
    implementation("com.google.code.gson:gson:2.10.1")

    // Gemini AI runs server-side via Cloud Functions; client uses callable.

    // Media3 + Agora SDK + pdfium all live in :feature:content.
    // QuizXApplication needs Cache + DownloadManager types to declare
    // it implements DownloadProvider — those come transitively via
    // :feature:content's `api(media3-exoplayer + media3-database)`
    // declarations, so :app declares no Media3 dep directly.

    // Unit tests (run on JVM via `./gradlew test`)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("io.mockk:mockk:1.13.10")
    testImplementation("com.google.truth:truth:1.4.2")

    // Instrumented + Compose UI tests (run on a device/emulator via
    // `./gradlew connectedAndroidTest`). Compose UI test artifact is
    // declared explicitly so feature-module Compose tests can also
    // depend on it; the BOM above already pins the version.
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
