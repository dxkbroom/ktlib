pluginManagement {
    includeBuild("../../tooling/rust-kmp")
    repositories {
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
    repositories {
        ivy("https://github.com/WebAssembly/binaryen/releases/download") {
            content { includeModule("com.github.webassembly", "binaryen") }
            patternLayout { artifact("version_[revision]/binaryen-version_[revision]-[classifier].[ext]") }
            metadataSources { artifact() }
        }
        mavenCentral()
        google()
    }
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
}
rootProject.name = "consumer-features"
include(":json-app", ":kotlin-blood-app", ":json-lumis", ":kotlin-blood-lumis")
project(":json-app").projectDir = file("apps/json")
project(":kotlin-blood-app").projectDir = file("apps/kotlin-blood")
project(":json-lumis").projectDir = file("libraries/json")
project(":kotlin-blood-lumis").projectDir = file("libraries/kotlin-blood")
include(":json-android", ":kotlin-blood-android")
project(":json-android").projectDir = file("android/json")
project(":kotlin-blood-android").projectDir = file("android/kotlin-blood")
