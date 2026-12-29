plugins {
    base
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.testballoon) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.spotless)
}

allprojects {
    group = "io.github.dxkbroom"
    version = "0.1.0-SNAPSHOT"
}

spotless {
    kotlin {
        target("modules/**/*.kt", "examples/**/*.kt", "tooling/**/*.kt", "smoke-consumer/**/*.kt")
        targetExclude("**/build/**", "**/.gradle/**")
        ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build/**", "**/.gradle/**")
        ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
    }
}

val publishedModules = listOf(":modules:text", ":modules:measure", ":modules:android")
tasks.register("publishSmoke") {
    group = "publishing"
    description = "Publish only to the local build/maven-repo directory."
    dependsOn(publishedModules.map { "$it:publishAllPublicationsToSmokeRepository" })
}

subprojects {
    if (path.startsWith(":modules:") || path.startsWith(":examples:")) {
        pluginManager.apply("dev.detekt")
        extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
            config.setFrom(rootProject.file("config/detekt/detekt.yml"))
            buildUponDefaultConfig = false
        }
        dependencies.add("detektPlugins", project(":tooling:lint-rules"))
    }
}
