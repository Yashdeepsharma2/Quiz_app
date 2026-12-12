// :data:gamification — gamification + creator-progression domain.
//
// Owns:
//   - gamification model + repository (server-managed via
//     checkAndUpdateStreak / claimReferralBonus Cloud Functions)
//   - GamificationManager (CF client wrapper)
//   - reportedQuestions model + repository
//   - operations report repository (owner-side count() aggregations)

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.gamification"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")

    implementation(libs.coroutines.play)
}
