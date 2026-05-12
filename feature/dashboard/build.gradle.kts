// :feature:dashboard — student-side navigation hub.
//
// Holds: BatchList + BatchDetail (browse/buy), Materials (subject /
// chapter / content tree), Discovery + Search, Leaderboard,
// Referrals, plus DashboardScreen + StudentMainScreen which compose
// the bottom-nav between dashboard / materials / quiz history /
// profile / search.
//
// This is the one feature module that legitimately depends on other
// :feature:* modules. The dashboard's bottom-nav and quick-action
// buttons need to render the Profile, MyCourses, QuizHistory composables
// so they can sit inside the same NavHost. Anywhere else this would
// be a smell; for the navigation hub it is the right shape.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.dashboard"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))

    // Data layer.
    implementation(project(":data:user"))
    implementation(project(":data:batch"))
    implementation(project(":data:test"))
    implementation(project(":data:engagement"))
    implementation(project(":data:gamification"))
    implementation(project(":data:cache"))

    // Cross-feature composables embedded inside the navigation hub.
    implementation(project(":feature:profile"))
    implementation(project(":feature:purchases"))
    implementation(project(":feature:quiz"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
