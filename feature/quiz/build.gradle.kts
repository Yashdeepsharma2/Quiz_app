// :feature:quiz — student-side quiz taking + history.
//
// Holds: TakeQuiz (the live attempt screen) + VM, QuizList + VM,
// QuizHistory + VM, QuizReview + VM, QuizResult, SubmitQuiz, the
// AnalysisScreen for post-attempt breakdowns, and the api/quiz/
// callable wrappers (GetQuiz, SubmitQuizApi).
//
// Also owns SyncManager — the WorkManager helper that drains the
// pending TestAttemptEntity rows from :data:cache when the network
// returns. SyncManager moved here because it's only enqueued from
// the quiz flow.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.quiz"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:test"))
    implementation(project(":data:engagement"))    // BookmarkRepository
    implementation(project(":data:gamification"))  // ReportedQuestionRepository
    implementation(project(":data:payment"))       // ItemId
    implementation(project(":data:realtime"))      // TeamQuizRepository
    implementation(project(":data:cache"))         // CacheManager + AppDatabase
    implementation(project(":test-engine"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // WorkManager for SyncManager — drains the cached
    // TestAttemptEntity rows when the network returns.
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    
    // For AI Translation serialization
    implementation("com.google.code.gson:gson:2.10.1")
}
