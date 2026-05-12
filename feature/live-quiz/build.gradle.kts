// :feature:live-quiz — host-paced live quiz session screens.
//
// Holds: LiveCreateScreen (creator), LiveJoinScreen (student),
// LiveHostScreen + ViewModel (creator-facing host UI),
// LiveStudentScreen + ViewModel (student-facing player UI),
// LiveEntryViewModels (shared lobby state).

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.live"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:realtime"))
    // Live session screens render Question rows during gameplay.
    implementation(project(":data:test"))
}
