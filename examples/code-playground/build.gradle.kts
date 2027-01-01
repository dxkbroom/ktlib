import org.jetbrains.compose.desktop.application.dsl.TargetFormat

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
        namespace = "io.github.dxkbroom.examples.code.playground.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 28
        withHostTestBuilder { sourceSetTreeName = "test" }
    }
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "code-playground.js" }
        }
        binaries.executable()
    }
    if (System.getProperty("os.name").startsWith("Mac", ignoreCase = true)) {
        listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
            target.binaries.framework {
                baseName = "Shared"
                isStatic = true
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":modules:uikit"))
            implementation(project(":modules:code-compose"))
            implementation(project(":modules:code-explorer"))
            implementation(project(":modules:diff-review"))
            implementation(project(":modules:lumis-nieve"))
            implementation(libs.compose.mp.runtime)
            implementation(libs.compose.mp.foundation)
            implementation(libs.compose.mp.ui)
            implementation(libs.icons.lucide)
            implementation(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
        named("androidHostTest") {
            dependencies { implementation(libs.junit4) }
        }
        for (name in listOf("desktopMain", "androidMain")) {
            named(name) { dependencies { implementation(libs.ktor.client.okhttp) } }
        }
        named("wasmJsMain") { dependencies { implementation(libs.ktor.client.js) } }
        findByName("iosMain")?.dependencies { implementation(libs.ktor.client.darwin) }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.dxkbroom.examples.code.playground.DesktopMainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "code-playground"
            packageVersion = "0.1.0"
            description = "A multiplatform gallery for the ktlib code surfaces"
        }
    }
}

tasks
    .matching { it.name == "wasmJsProductionExecutableCompileSync" }
    .configureEach {
        mustRunAfter("wasmJsBrowserDevelopmentWebpack")
    }
