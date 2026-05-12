// :feature:notes — student-side notes list + editor.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.notes"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:engagement"))
}
