// :feature:notifications — in-app notification list, detail, and the
// owner-side announcement composer.
//
// FCMService + NotificationHandler stay in :app because:
//   - FCMService imports MainActivity to build a launcher PendingIntent
//   - It references R.drawable.ic_notification (resource in :app/res/)
//   - The Service needs a manifest <service> registration in :app
// Extracting them would require a Hilt EntryPoint for the launcher
// class plus moving the drawable into a shared resource module —
// not worth the extra ceremony today.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.notifications"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:engagement"))

    // CreateAnnouncement calls sendTopicNotification CF.
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-functions")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
