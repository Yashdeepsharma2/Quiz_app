package com.studypur.quizx.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/**
 * Wires Hilt + KSP into a module so its `@HiltViewModel`s, `@Inject`
 * constructors, and `@Module` declarations get processed.
 *
 * Note: `:app` keeps applying `com.google.dagger.hilt.android` itself
 * because the application module additionally needs `@HiltAndroidApp`
 * support. Feature/data modules apply this plugin so they can
 * contribute bindings into the app's component graph without each
 * needing a full Hilt plugin block.
 */
class AndroidHiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("com.google.devtools.ksp")
                apply("com.google.dagger.hilt.android")
            }

            dependencies {
                "implementation"("com.google.dagger:hilt-android:2.56.2")
                "ksp"("com.google.dagger:hilt-android-compiler:2.56.2")
            }
        }
    }
}
