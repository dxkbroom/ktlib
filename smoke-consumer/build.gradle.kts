plugins {
    kotlin("jvm") version "2.5.0"
    id("de.infix.testBalloon") version "1.2.1"
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("test") {
        dependencies {
            implementation(kotlin("test"))
            implementation("de.infix.testBalloon:testBalloon-framework-core:1.2.1")
            implementation("io.github.dxkbroom:detekt-testballoon:0.1.0-SNAPSHOT")
            implementation("dev.detekt:detekt-rules-style:2.0.0-alpha.8")
            // Detekt CLI normally supplies this runtime for built-in rule sets.
            runtimeOnly("dev.detekt:detekt-psi-utils:2.0.0-alpha.8")
        }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("compile-test-snippets", "true")
}
