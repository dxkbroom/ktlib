pluginManagement {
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
    }
}

rootProject.name = "ktlib"
include(":modules:text", ":modules:android", ":modules:measure", ":examples:cli", ":examples:android", ":tooling:lint-rules", ":tooling:lint-fixtures")
