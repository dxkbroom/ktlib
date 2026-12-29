plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.testballoon)
}

kotlin {
    jvmToolchain(17)
    jvm("desktop")
    android {
        namespace = "io.github.dxkbroom.examples.multiplatform.shared"
        compileSdk = 36
        minSdk = 28
        withHostTestBuilder { sourceSetTreeName = "test" }
    }
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "multiplatform.js" }
        }
        binaries.executable()
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":modules:measure"))
            implementation(project(":modules:satteri-compose"))
            implementation(libs.compose.mp.runtime)
            implementation(libs.coroutines.core)
            implementation(libs.compose.mp.foundation)
            implementation(libs.compose.mp.ui)
            implementation(libs.compose.mp.material3)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
        named("desktopMain") {
            dependencies { implementation(compose.desktop.currentOs) }
        }
        named("androidHostTest") {
            dependencies { implementation(libs.junit4) }
        }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.dxkbroom.examples.multiplatform.DesktopMainKt"
        nativeDistributions {
            packageName = "ktlib-storage-converter"
            packageVersion = "0.1.0"
        }
    }
}

plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
    project.the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().download =
        false
}

rootProject.plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
    rootProject.the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().download =
        false
}
