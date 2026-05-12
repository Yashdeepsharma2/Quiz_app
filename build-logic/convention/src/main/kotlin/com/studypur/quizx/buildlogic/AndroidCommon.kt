package com.studypur.quizx.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.JavaVersion
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * Shared Android settings applied by every Android convention plugin —
 * application, library, feature. Keeps a single source of truth for
 * compileSdk / minSdk / Java + Kotlin target version. To bump any of
 * these, change one line here and every module picks it up.
 */
internal fun Project.configureKotlinAndroid(
    commonExtension: CommonExtension<*, *, *, *, *, *>
) {
    commonExtension.apply {
        compileSdk = 35

        defaultConfig {
            minSdk = 24
        }

        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }

    extensions.configure<KotlinAndroidProjectExtension> {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            // Kotlin 1.9.22's max language version. Bumping requires a
            // matching Compose-Compiler bump (see Color/Theme files).
            // freeCompilerArgs.add("-Xexplicit-api=strict") // enable when
            // we're ready for the noise of public-API enforcement.
        }
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(
            org.gradle.jvm.toolchain.JavaLanguageVersion.of(17)
        )
    }
}
