// :core-ui — shared Compose surface used by every feature module.
//
// Holds Material3 theme, role-driven color schemes, the standard
// loading / empty / error state composables, the AppMessage snackbar
// host, and the SecureScreen flag helper.
//
// Depends on :common for UserRole (the role-aware theme branches on
// it) but never on :core-firebase or any feature module.

plugins {
    id("quizx.android.library")
    id("quizx.android.compose")
}

android {
    namespace = "com.studypur.quizx.core.ui"
}

dependencies {
    implementation(project(":common"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")

    // Coil for remote-image loading. Exposed via `api()` so any feature
    // can use AsyncImage / rememberAsyncImagePainter without re-declaring
    // the dep, keeping image-loading consistent (single cache, single
    // configuration, single OkHttp pool).
    api("io.coil-kt:coil-compose:2.5.0")
}
