// :feature:battle — student-side 1v1 battle queue, arena, result.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.battle"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:realtime"))
    // BattleArenaScreen renders Question rows; needs the model class.
    implementation(project(":data:test"))
}
