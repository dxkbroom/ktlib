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
        maven {
            url = uri("../../build/maven-repo")
            content { includeGroup("io.github.dxkbroom") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "satteri-compose-smoke-consumer"
