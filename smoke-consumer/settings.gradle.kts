pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
    plugins { id("com.android.application") version "9.4.1" }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven {
            url = uri("../build/maven-repo")
            content { includeGroup("io.github.dxkbroom") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "ktlib-smoke-consumer"

include(":android")
