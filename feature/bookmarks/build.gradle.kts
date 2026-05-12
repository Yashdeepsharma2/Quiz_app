// :feature:bookmarks — student-side bookmarks list.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.bookmarks"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:engagement"))
}
