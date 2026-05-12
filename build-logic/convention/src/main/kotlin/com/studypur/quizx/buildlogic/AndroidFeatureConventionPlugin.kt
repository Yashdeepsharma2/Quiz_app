package com.studypur.quizx.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/**
 * Combines `quizx.android.library + quizx.android.compose +
 * quizx.android.hilt` and adds Hilt-Navigation-Compose so a feature
 * module's screens can use `hiltViewModel()` out of the box.
 *
 * After modularization, every `:feature:*` module's build script will
 * be a one-liner:
 *
 * ```
 * plugins {
 *     id("quizx.android.feature")
 * }
 * ```
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("quizx.android.library")
                apply("quizx.android.compose")
                apply("quizx.android.hilt")
            }

            dependencies {
                "implementation"("androidx.hilt:hilt-navigation-compose:1.2.0")
                "implementation"("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
                "implementation"("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
                "implementation"("androidx.navigation:navigation-compose:2.7.7")
            }
        }
    }
}
