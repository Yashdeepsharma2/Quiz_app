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

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.functions)
    implementation("com.google.firebase:firebase-firestore")

    implementation(libs.coroutines.play)
}
