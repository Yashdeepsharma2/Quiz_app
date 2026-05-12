package com.studypur.quizx.buildlogic

import com.android.build.gradle.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * Base for every non-application Android module: data modules,
 * core-firebase, core-ui, etc. Feature modules apply
 * `quizx.android.feature` instead, which extends this with Compose +
 * Hilt + nav-compose.
 */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("com.android.library")
                apply("org.jetbrains.kotlin.android")
            }

            extensions.configure<LibraryExtension> {
                configureKotlinAndroid(this)
                defaultConfig.targetSdk = 35
                // Library modules don't ship their own consumer ProGuard
                // rules unless they need to keep specific reflection
                // targets. Feature modules can opt in by adding
                // `consumerProguardFiles("consumer-rules.pro")` themselves.
            }
        }
    }
}
