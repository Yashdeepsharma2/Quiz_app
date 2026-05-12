// :test-engine — shared test-taking domain logic.
//
// Extracted as a peer of `:data:*` so :feature:quiz, :feature:battle,
// :feature:live-quiz, and any future feature can drive a test
// attempt without each one duplicating timer / save-answer / submit
// glue.
//
// Owns:
//   - StartTest, SaveAnswer, SubmitTest (Cloud Function callables
//     that wrap the corresponding `submitTestAttempt` server flow)
//   - TimerManager (per-question + total-time bookkeeping for live
//     attempts, also surfaces the auto-submit-on-expiry callback)
//   - AnalysisEngine (post-attempt result → analysis breakdown)
//   - GetResult (Firestore fetch helper for results/{attemptId})

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.testengine"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))
    implementation(project(":data:test"))
    implementation(project(":data:cache"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // AnalysisEngineTest is a pure JVM test — no Android instrumentation.
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.truth:truth:1.4.2")
}
