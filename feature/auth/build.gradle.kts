// :feature:auth — sign-in screens (phone OTP, email link), the
// LoginApi / VerifyOtpApi helpers that wrap Firebase Auth, plus the
// SendOtp / VerifyOtp / SendEmailLink / VerifyEmailLink flows.
//
// Note: the session-state plumbing (GetSession, SaveSession, Logout,
// SessionManager) lives in :core-firebase because every feature
// module needs to read the current user. AuthManager (a thin facade
// over those) also moved to :core-firebase during Phase 5.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.auth"
}

dependencies {
    implementation("com.google.firebase:firebase-firestore")
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    // Firebase Auth + phone-auth dependencies. firebase-auth is already
    // pulled in transitively via :core-firebase, but we declare it
    // explicitly here too because the feature uses Auth APIs directly.
    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-auth")
    implementation(libs.firebase.functions)
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")

    implementation(libs.coroutines.play)
}
