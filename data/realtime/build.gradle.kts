// :data:realtime — real-time / live state.
//
// Owns: battles, battleQueue, liveSessions, chats, doubts collections
// + their model classes (Battle, LiveSession, LiveParticipant,
// ChatMessage, DoubtRequest). Repositories: Battle, LiveSession,
// LiveChat. All three use snapshot listeners via callbackFlow so the
// UI can observe state changes in real time.

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.realtime"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    // BattleRepository + LiveSessionRepository fetch `Question` rows for
    // matchmaking / live-class question display, so they need the test
    // module's model class on the classpath.
    implementation(project(":data:test"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
