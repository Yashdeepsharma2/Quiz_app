// :core-firebase — Firebase-coupled cross-cutting helpers.
//
// Holds: Logger (Crashlytics-backed), Analytics (Firebase Analytics
// wrapper with typed event constants), FirebaseConfig (callable
// function name + collection/field constants), and the FirebaseModule
// Hilt provider. Firebase BoM lives here so :common can stay pure.

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.core.firebase"

    // Logger reads BuildConfig.DEBUG to gate verbose logcat output in
    // release builds. Each library module gets its own BuildConfig
    // class generated from the variant's debuggable flag.
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":common"))

    api(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-analytics")
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.functions)
    implementation("com.google.firebase:firebase-storage")
    implementation(libs.firebase.auth)
    implementation("com.google.firebase:firebase-crashlytics"); implementation(libs.firebase.messaging)
    // Remote Config: powers feature flags + min-version enforcement.
    implementation("com.google.firebase:firebase-config")
    // Performance Monitoring SDK powers PerfTracer + automatic
    // network-request traces. Plugin is applied at :app level only.
    api("com.google.firebase:firebase-perf")

    // Session helpers (.await on Tasks).
    implementation(libs.coroutines.play)
}
