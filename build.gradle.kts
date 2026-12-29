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
        val kotlinSources = fileTree("src") { include("**/*.kt") }
        extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
            source.setFrom(kotlinSources)
            config.setFrom(rootProject.file("config/detekt/detekt.yml"))
            buildUponDefaultConfig = false
        }
        dependencies.add("detektPlugins", project(":tooling:lint-rules"))
    }
}

// Plain source analysis and compilation-aware analysis are intentionally separate.
// The latter is the only task advertised as semantic lint.
tasks.register("syntaxLint") {
    group = "verification"
    description = "Run Detekt's syntax-only lint on library and example modules."
    dependsOn(
        ":modules:text:detekt",
        ":modules:measure:detekt",
        ":modules:android:detekt",
        ":examples:cli:detekt",
        ":examples:android:detekt",
    )
}

val semanticLint =
    tasks.register("semanticLint") {
        group = "verification"
        description =
            "Run type-resolved Detekt on JVM, KMP JVM and Android debug compilations; verify custom lint fixture."
        dependsOn(
            ":modules:text:detektMain",
            ":modules:measure:detektMainJvm",
            ":modules:android:detektDebug",
            ":examples:cli:detektMain",
            ":examples:android:detektDebug",
            ":tooling:lint-fixtures:verifySemanticLint",
        )
    }

tasks.named("check") {
    dependsOn("syntaxLint", semanticLint)
}
