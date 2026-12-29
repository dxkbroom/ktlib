plugins {
    kotlin("multiplatform") version "2.5.0"
    id("io.github.dxkbroom.rust-kmp") version "0.1.0-SNAPSHOT"
}

kotlin {
    jvmToolchain(17)
    jvm("desktop")
}

rust {
    // Reuse the independent sample crate to avoid another implementation.
    crateDirectory = layout.projectDirectory.dir("../../examples/rust-native/rust")
    libraryName = "checked_math_core"
    jvm { features = setOf("jni") }
}
