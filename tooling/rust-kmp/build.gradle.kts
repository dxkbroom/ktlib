plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.sam.with.receiver") version "2.5.0"
    id("de.infix.testBalloon") version "1.2.1"
    `java-gradle-plugin`
    `maven-publish`
}

group = "io.github.dxkbroom"

version = "0.1.0-SNAPSHOT"

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        dependencies {
            implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
            implementation("com.android.tools.build:gradle:9.4.1")
        }
    }
    sourceSets.named("test") {
        dependencies {
            implementation(kotlin("test"))
            implementation(project.dependencies.gradleTestKit())
            implementation("de.infix.testBalloon:testBalloon-framework-core:1.2.1")
        }
    }
}

samWithReceiver { annotation("org.gradle.api.HasImplicitReceiver") }

gradlePlugin {
    plugins {
        create("rustKmp") {
            id = "io.github.dxkbroom.rust-kmp"
            implementationClass = "io.github.dxkbroom.rust.gradle.RustKmpPlugin"
            displayName = "Rust for Kotlin Multiplatform"
            description =
                "Build Cargo libraries and wire native artifacts into Kotlin Multiplatform"
        }
    }
}

publishing {
    repositories {
        maven {
            name = "smoke"
            url = layout.projectDirectory.dir("../../build/maven-repo").asFile.toURI()
        }
    }
}
