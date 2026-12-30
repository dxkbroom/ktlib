plugins {
    kotlin("jvm") version "2.5.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0"
    id("de.infix.testBalloon") version "1.2.1"
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("test") {
        dependencies {
            implementation(kotlin("test"))
            implementation("de.infix.testBalloon:testBalloon-framework-core:1.2.1")
            implementation("io.github.dxkbroom:satteri-compose:0.3.0")
            implementation("org.jetbrains.compose.material3:material3:1.11.0-alpha07")
        }
    }
}
