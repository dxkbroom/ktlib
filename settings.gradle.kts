pluginManagement {
    includeBuild("tooling/rust-kmp")
    repositories {
        mavenCentral {
            content {
                excludeGroupByRegex("com\\.android.*")
                excludeGroupByRegex("androidx.*")
            }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral {
            content {
                excludeGroupByRegex("com\\.android.*")
                excludeGroupByRegex("androidx.*")
            }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
    }
}

rootProject.name = "ktlib"

include(
    ":modules:text",
    ":modules:android",
    ":modules:measure",
    ":modules:satteri",
    ":modules:satteri-compose",
    ":examples:cli",
    ":examples:rust-native",
    ":examples:android",
    ":examples:multiplatform",
    ":examples:multiplatform:androidApp",
    ":tooling:detekt-testballoon",
    ":tooling:lint-rules",
    ":tooling:lint-fixtures",
)
