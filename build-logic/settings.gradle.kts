// Standalone settings file for the included build that hosts our
// convention plugins. Keeping convention plugins in an included build
// (rather than a buildSrc directory) means they don't have to recompile
// on every build of the main project.

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "build-logic"
include(":convention")
