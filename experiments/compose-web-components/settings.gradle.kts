pluginManagement {
    repositories {
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
    versionCatalogs { create("libs") { from(files("../../gradle/libs.versions.toml")) } }
}

rootProject.name = "compose-web-components"

include(":lumis", ":uikit", ":code-compose")
project(":lumis").projectDir = file("web-modules/lumis")
project(":uikit").projectDir = file("web-modules/uikit")
project(":code-compose").projectDir = file("web-modules/code-compose")
