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
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    // VerifyOtp creates the user doc; needs User + GetUserApi.
    implementation(project(":data:user"))

    // Firebase Auth + phone-auth dependencies. firebase-auth is already
    // pulled in transitively via :core-firebase, but we declare it
    // explicitly here too because the feature uses Auth APIs directly.
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.android.gms:play-services-auth:20.7.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
