plugins {
    kotlin("jvm") version "2.5.0"
    id("com.android.application") apply false
    application
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        dependencies {
            implementation("io.github.dxkbroom:text:0.1.0-SNAPSHOT")
            implementation("io.github.dxkbroom:measure:0.1.0-SNAPSHOT")
        }
    }
}

application { mainClass.set("io.github.dxkbroom.smoke.MainKt") }
