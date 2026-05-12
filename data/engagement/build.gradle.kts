// :data:engagement — student engagement + platform messaging.
//
// Owns: bookmarks, notes, userNotifications, announcements,
// creatorRequests collections. Repositories: Bookmark, Note,
// Notification, Announcement, CreatorRequest.

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.engagement"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
