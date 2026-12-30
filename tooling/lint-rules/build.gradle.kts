plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.testballoon)
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        dependencies {
            compileOnly(libs.detekt.api)
            compileOnly(libs.kotlin.compiler.embeddable)
        }
    }
    sourceSets.named("test") {
        dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
            implementation(libs.detekt.api)
            implementation(project(":tooling:detekt-testballoon"))
            // Semantic fixture classpath only: resolve the real forbidden annotation.
            runtimeOnly(libs.junit.jupiter.api)
        }
    }
}

// Make semantic fixtures fail on invalid Kotlin, not silently tolerate unresolved references.
tasks.withType<Test>().configureEach {
    systemProperty("compile-test-snippets", "true")
}
