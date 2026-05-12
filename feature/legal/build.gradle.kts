// :feature:legal — privacy policy, terms of service, refund policy.
//
// Pure UI; depends on :core-ui only. Smallest possible feature
// module — chosen first to validate the convention plugin shape.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.legal"
}

dependencies {
    implementation(project(":core-ui"))
}
