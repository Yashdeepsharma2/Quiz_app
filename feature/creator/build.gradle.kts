// :feature:creator — content-creator surface.
//
// Holds: CreatorDashboard, CreatorAnalytics + screen, batch CRUD
// (Create/Edit/Manage + Add Subject/Chapter), content management
// (Manage/Upload), earnings (Add Payout Details / My Earnings /
// Request Payout), questions (Add/Manage/AIGenerator/QuestionParser/
// ZipParser/ReviewReports), quiz CRUD (Create/Edit/Manage).
//
// AIGenerator + QuestionParser + ZipParser do client-side parsing of
// uploaded question bundles (DOCX, ZIP) before the server validates
// them; AIGenerator wraps the `generateAIQuestions` Cloud Function.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.creator"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))

    // Data layer touched by creator screens.
    implementation(project(":data:batch"))
    implementation(project(":data:test"))
    implementation(project(":data:payment"))      // EarningsRepository
    implementation(project(":data:gamification")) // ReportedQuestionRepository

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-storage")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // QuestionParser parses JSON question bundles via Gson; ZipParser
    // uses standard java.util.zip (no extra dep).
    implementation("com.google.code.gson:gson:2.10.1")
}
