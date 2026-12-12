// :data:batch — curriculum domain.
//
// Owns: batches, subjects, chapters, contents Firestore collections
// plus their model classes. Repositories: BatchRepository,
// SubjectRepository, ChapterRepository, ContentRepository.

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.batch"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-firestore")

    implementation(libs.coroutines.play)
}
