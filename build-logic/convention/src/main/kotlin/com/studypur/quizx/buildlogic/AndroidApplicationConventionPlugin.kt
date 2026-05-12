package com.studypur.quizx.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * Applied by `:app`. Sets up an Android *application* with the shared
 * compileSdk / minSdk / Java + Kotlin targets. Application-specific bits
 * (versionCode/Name, signingConfigs, BuildConfig fields, applicationId)
 * stay in `:app/build.gradle.kts` because they're inherently per-app.
 */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("com.android.application")
                apply("org.jetbrains.kotlin.android")
            }

            extensions.configure<ApplicationExtension> {
                configureKotlinAndroid(this)
                defaultConfig.targetSdk = 35
            }
        }
    }
}
