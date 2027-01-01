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
    ":modules:uikit",
    ":modules:lumis",
    ":modules:lumis-nieve",
    ":modules:code-compose",
    ":modules:code-explorer",
    ":modules:diff-review",
    ":modules:satteri-code",
    ":examples:code-playground",
    ":examples:code-playground:androidApp",
    ":modules:satteri",
    ":modules:satteri-compose",
    ":examples:satteri-playground",
    ":examples:satteri-playground:androidApp",
    ":examples:uikit-gallery",
    ":examples:uikit-gallery:androidApp",
    ":tooling:detekt-testballoon",
    ":tooling:lint-rules",
    ":tooling:lint-fixtures",
)
