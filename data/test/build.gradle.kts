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

    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")

    implementation(libs.coroutines.play)
}
