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
        ivy("https://github.com/WebAssembly/binaryen/releases/download") {
            content { includeModule("com.github.webassembly", "binaryen") }
            patternLayout {
                artifact("version_[revision]/binaryen-version_[revision]-[classifier].[ext]")
            }
            metadataSources { artifact() }
        }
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
    ":core:lumis",
    ":core:lumis-nieve",
    ":core:satteri",
    ":ui:code-compose",
    ":ui:code-explorer",
    ":ui:diff-review",
    ":ui:satteri-code",
    ":ui:satteri-compose",
    ":ui:uikit",
    ":examples:code-playground",
    ":examples:code-playground:androidApp",
    ":examples:satteri-playground",
    ":examples:satteri-playground:androidApp",
    ":examples:uikit-gallery",
    ":examples:uikit-gallery:androidApp",
    ":tooling:detekt-testballoon",
    ":tooling:lint-rules",
    ":tooling:lint-fixtures",
)
