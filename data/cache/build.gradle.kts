// :data:cache — Room-backed offline cache.
//
// Owns: AppDatabase + DAO + Entity classes for offline persistence,
// CacheManager (Batch/Subject/Chapter/Content/Test/Question facade),
// DownloadContent helper for queueing downloads while online.
//
// SyncManager stays in :app for now because it pulls in test_engine
// helpers (SubmitTest, TestAttempt) that have wider coupling. Move
// SyncManager only after :feature:quiz extracts test_engine into a
// shared module.

plugins {
    id("quizx.android.library")
    // KSP only (no Hilt — :data:cache has no @Inject / @Module annotations).
    // Room's annotation processor runs through KSP.
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.studypur.quizx.data.cache"
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))
    // Cache stores model rows from :data:batch and :data:test.
    implementation(project(":data:batch"))
    implementation(project(":data:test"))

    // Room
    val roomVersion = libs.versions.room.get()
    api("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
}
