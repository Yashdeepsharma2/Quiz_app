// :feature:content — content viewers + AI doubt-solver chat panel.
//
// Holds:
//   - ContentScreen (top-level dispatcher PDF/Video/Live)
//   - SecurePdfViewer (pdfium)
//   - SecureVideoPlayer + SecureDownloadManager + VideoDownloadService
//     (Media3 ExoPlayer with DRM)
//   - LiveStreamScreen + LiveChatPanel + LiveChatViewModel (Agora SDK)
//   - DynamicWatermark (overlay rendered on top of all viewers)
//   - AIChatbotPanel + AIDoubtSolver (calls solveAIDoubt CF)
//   - api/agora/AgoraTokenApi (CF wrapper)
//   - DownloadProvider interface + DefaultDownloadProvider impl —
//     QuizXApplication holds a DefaultDownloadProvider instance and
//     delegates to it so the actual Media3 cache + download-manager
//     construction lives here, not in :app.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.content"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:user"))      // GetUserApi for chat
    implementation(project(":data:batch"))     // Content + ContentType models
    implementation(project(":data:realtime"))  // LiveChatRepository + ChatModels

    // Agora real-time engine for live classes.
    implementation("io.agora.rtc:full-sdk:4.2.6")

    // Media3 (ExoPlayer) for HLS / DASH / DRM playback + offline downloads.
    //
    // media3-exoplayer + media3-database are exposed via `api()` because
    // [DownloadProvider]'s method signatures reference Media3 types
    // ([Cache], [DownloadManager]). Without `api()` the `:app`
    // QuizXApplication cannot implement the interface unless it
    // re-declares those Media3 deps itself. Everything else is
    // implementation-only because no other module touches Media3 types
    // directly.
    val media3Version = "1.5.1"
    api("androidx.media3:media3-exoplayer:$media3Version")
    api("androidx.media3:media3-database:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")
    implementation("androidx.media3:media3-exoplayer-workmanager:$media3Version")

    // pdfium-android for the secure PDF viewer.
    implementation("com.github.barteksc:pdfium-android:1.9.2")

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-storage")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
