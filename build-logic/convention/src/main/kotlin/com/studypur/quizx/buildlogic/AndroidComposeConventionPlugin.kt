package com.studypur.quizx.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/**
 * Adds Jetpack Compose + Material3 + tooling to whatever Android
 * module applies it. Used by `:app`, `:core-ui`, and every
 * `:feature:*` module via the feature convention plugin.
 */
class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            // We don't depend on a specific Android plugin here — caller
            // applies either application or library first, then composes
            // this plugin on top. Match against either by reading the
            // common extension.
            val androidExtension = extensions.findByName("android")
                ?: error("quizx.android.compose must be applied AFTER an Android plugin")
            (androidExtension as CommonExtension<*, *, *, *, *, *>).apply {
                buildFeatures.compose = true
                composeOptions {
                    // Tied to Kotlin 1.9.22 — same value used in
                    // app/build.gradle.kts. Bumping Kotlin requires
                    // bumping this as well, see
                    // https://androidx.dev/storage/compose-compiler/repository
                    kotlinCompilerExtensionVersion = "1.5.10"
                }
            }

            dependencies {
                val composeBom = "androidx.compose:compose-bom:2024.01.00"
                "implementation"(platform(composeBom))
                "androidTestImplementation"(platform(composeBom))

                "implementation"("androidx.compose.ui:ui")
                "implementation"("androidx.compose.ui:ui-graphics")
                "implementation"("androidx.compose.material3:material3")
                "implementation"("androidx.compose.material:material-icons-extended")
                "implementation"("androidx.compose.runtime:runtime")
                "implementation"("androidx.activity:activity-compose:1.8.2")

                // Tooling: previews + layout inspector are debug-only so
                // they never ship in release.
                "debugImplementation"("androidx.compose.ui:ui-tooling")
                "implementation"("androidx.compose.ui:ui-tooling-preview")

                "androidTestImplementation"("androidx.compose.ui:ui-test-junit4")
                "debugImplementation"("androidx.compose.ui:ui-test-manifest")
            }
        }
    }
}
