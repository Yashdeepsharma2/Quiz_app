// :feature:profile — student profile, link-email flow, creator
// request, account deletion, leaderboard / referral entry points.
//
// Deletion uses SendOtp (re-auth) which lives in :core-firebase.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.profile"
}

dependencies {
    implementation(project(":data:test"))
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:user"))
    implementation(project(":data:engagement"))
    implementation(project(":data:gamification"))

    // DeleteAccount calls deleteMyAccount CF; LinkEmail calls Firebase Auth.
    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-functions")
    implementation(libs.coroutines.play)
}
