pluginManagement {
    repositories {
        maven {
            url = uri("../../build/maven-repo")
            content { includeGroupByRegex("io\\.github\\.dxkbroom.*") }
        }
        mavenCentral {
            content {
                excludeGroupByRegex("com\\.android.*")
                excludeGroupByRegex("androidx.*")
            }
        }
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven {
            url = uri("../../build/maven-repo")
            content { includeGroupByRegex("io\\.github\\.dxkbroom.*") }
        }
        mavenCentral()
        google()
    }
}

rootProject.name = "rust-plugin-published-consumer"
