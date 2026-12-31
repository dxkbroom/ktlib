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
            implementation("io.github.dxkbroom:uikit:0.1.0")
        }
    }
}
