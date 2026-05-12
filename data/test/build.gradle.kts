// :data:test — test/quiz domain.
//
// Owns: tests, questions, questionsPrivate, testAttempts, results,
// enrollments, testAccess collections plus their model classes.
// Repositories: TestRepository, QuestionRepository,
// TestAttemptRepository, ResultRepository, EnrollmentRepository.

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.test"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
}
