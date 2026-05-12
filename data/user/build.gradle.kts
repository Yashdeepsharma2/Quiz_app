// :data:user — User model + UserRepository.
//
// Owns the `users` Firestore collection and the User data class. Does
// NOT own session management (GetSession / SaveSession / SessionManager
// stay in :app for now since they touch SecurePrefs + Firebase Auth
// state, which crosses concerns).

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.user"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    // Storage drives avatar uploads (UserRepository.uploadAvatar).
    implementation("com.google.firebase:firebase-storage")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
