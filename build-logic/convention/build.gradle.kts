/*
 * Convention-plugin module. Each plugin here distils the Android, Kotlin,
 * Compose, and Hilt boilerplate that every QuizX module needs into a
 * single id, e.g. `quizx.android.feature`. Modules apply that id and
 * inherit the conventions instead of copying ~80 lines into every
 * `build.gradle.kts`.
 */
plugins {
    `kotlin-dsl`
}

group = "com.studypur.quizx.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Versions kept in sync with root project's plugins block in
    // ../../build.gradle.kts. When you bump AGP / Kotlin / Compose at the
    // root, also bump them here.
    compileOnly("com.android.tools.build:gradle:8.6.1")
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:2.1.21")
    compileOnly("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.1.21")
    compileOnly("com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.1.21-2.0.1")
    compileOnly("com.google.dagger:hilt-android-gradle-plugin:2.56.2")
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "quizx.android.application"
            implementationClass = "com.studypur.quizx.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "quizx.android.library"
            implementationClass = "com.studypur.quizx.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidFeature") {
            id = "quizx.android.feature"
            implementationClass = "com.studypur.quizx.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("androidCompose") {
            id = "quizx.android.compose"
            implementationClass = "com.studypur.quizx.buildlogic.AndroidComposeConventionPlugin"
        }
        register("androidHilt") {
            id = "quizx.android.hilt"
            implementationClass = "com.studypur.quizx.buildlogic.AndroidHiltConventionPlugin"
        }
    }
}
