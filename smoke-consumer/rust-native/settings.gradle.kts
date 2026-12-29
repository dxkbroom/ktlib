pluginManagement {
    repositories {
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
        mavenCentral()
    }
}

rootProject.name = "rust-native-smoke-consumer"
