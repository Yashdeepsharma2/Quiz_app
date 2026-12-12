
import groovy.json.JsonSlurper
import java.io.FileInputStream
import java.util.Properties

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

android {
    namespace = "com.studypur.quizx"
    // Offline emulator smoke tests target the isolated staging build only.
    if (providers.gradleProperty("quizx.instrumentStaging").orNull == "true") {
        testBuildType = "staging"
    }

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

    // Only explicit CI verification builds may assemble an unsigned release.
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

    val unsignedCiBuild = providers.gradleProperty("unsignedCiBuild").orNull == "true"
    val releaseReady = hasReleaseKeystore && !keystoreProperties.getProperty("KEY_ALIAS").isNullOrBlank() &&
        !keystoreProperties.getProperty("KEY_PASSWORD").isNullOrBlank()
    tasks.matching { it.name in setOf("packageRelease", "packageReleaseBundle", "bundleRelease", "assembleRelease") }
        .configureEach {
            doFirst { check(releaseReady || unsignedCiBuild) { "Release signing credentials are required" } }
        }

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
        create("staging") {
            initWith(getByName("debug"))
            matchingFallbacks += "debug"
            versionNameSuffix = "-local"
            val host = providers.gradleProperty("quizx.emulatorHost").orElse("10.0.2.2").get()
            require(host in setOf("10.0.2.2", "127.0.0.1")) { "Use the AVD bridge or adb reverse" }
            buildConfigField("String", "EMULATOR_HOST", "\"$host\"")
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
        }
        release {
            signingConfig = if (hasReleaseKeystore) signingConfigs.getByName("release") else null
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Release crashes need the R8 mapping uploaded so Crashlytics
            // can deobfuscate stack traces.
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = !unsignedCiBuild
            }
        }
    }
}

// Never let Google Services fall back to the existing app-wide client for staging.
val stagingClient = layout.projectDirectory.file("src/staging/google-services.json")
tasks.matching { it.name == "processStagingGoogleServices" }.configureEach {
    doFirst {
        val client = stagingClient.asFile
        check(client.isFile) { "Provide a local demo-quizx staging client configuration" }
        val info = (JsonSlurper().parse(client) as Map<*, *>)["project_info"] as? Map<*, *>
        check(info?.get("project_id") == "demo-quizx") { "Staging only accepts demo-quizx" }
    }
}

dependencies {
    // Compose BOM, Material3, Compose-tooling, and Hilt processor are all
    // contributed by the convention plugins above. Only app-specific
    // dependencies live here.

    implementation(project(":common")); implementation(project(":core-ui")); implementation(project(":core-firebase")); listOf(":data:user", ":data:batch", ":data:test", ":data:payment", ":data:gamification", ":data:engagement", ":data:realtime", ":data:cache", ":test-engine", ":feature:legal", ":feature:bookmarks", ":feature:notes", ":feature:battle", ":feature:live-quiz", ":feature:auth", ":feature:notifications", ":feature:profile", ":feature:payments", ":feature:purchases", ":feature:quiz", ":feature:content", ":feature:dashboard", ":feature:creator", ":feature:owner").forEach { implementation(project(it)) }; implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.security:security-crypto:1.1.0")

    // Hilt navigation-compose isn't part of the hilt convention plugin
    // because library/data modules don't need nav. The :app module does.
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Firebase. BoM 34.x dropped the deprecated KTX shim modules; we already
    // use the main module APIs (FirebaseFirestore.getInstance() style) so the
    // upgrade is no-code. https://firebase.google.com/support/release-notes/android
    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-analytics")
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation("com.google.firebase:firebase-storage")
    implementation(libs.firebase.functions)
    implementation(libs.firebase.messaging)
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-perf")
    debugImplementation(libs.firebase.appcheck.debug)
    releaseImplementation(libs.firebase.appcheck.playintegrity)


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
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("io.mockk:mockk:1.13.10")
    testImplementation(libs.truth)

    // Instrumented + Compose UI tests (run on a device/emulator via
    // `./gradlew connectedAndroidTest`). Compose UI test artifact is
    // declared explicitly so feature-module Compose tests can also
    // depend on it; the BOM above already pins the version.
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
