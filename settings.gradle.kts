
pluginManagement {
    // The build-logic included build hosts our `quizx.android.*`
    // convention plugins. Pulled in BEFORE pluginManagement.repositories
    // because the plugins themselves are resolved from the included
    // build, not a Maven repo.
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven(url = "https://jitpack.io")
    }
}

rootProject.name = "Quiz-X"
include(":app", ":common", ":core-ui", ":core-firebase", ":data:user", ":data:batch", ":data:test", ":data:payment", ":data:gamification", ":data:engagement", ":data:realtime", ":data:cache", ":feature:legal", ":feature:bookmarks", ":feature:notes", ":feature:battle", ":feature:live-quiz", ":feature:auth", ":feature:notifications", ":feature:profile", ":feature:payments", ":feature:purchases", ":test-engine", ":feature:quiz", ":feature:content", ":feature:dashboard", ":feature:creator", ":feature:owner")
