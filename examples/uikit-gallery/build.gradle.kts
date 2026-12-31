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
        namespace = "io.github.dxkbroom.examples.uikit.gallery.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 28
        withHostTestBuilder { sourceSetTreeName = "test" }
    }
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "uikit-gallery.js" }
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
            implementation(libs.compose.mp.runtime)
            implementation(libs.compose.mp.foundation)
            implementation(libs.compose.mp.ui)
            implementation(libs.icons.lucide)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
        named("androidHostTest") {
            dependencies { implementation(libs.junit4) }
        }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.dxkbroom.examples.uikit.gallery.DesktopMainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "uikit-gallery"
            packageVersion = "0.1.0"
            description = "A multiplatform gallery for the ktlib UIKit design system"
            linux { iconFile.set(project.file("src/desktopMain/resources/uikit.png")) }
            windows { iconFile.set(project.file("icons/uikit.ico")) }
            macOS { iconFile.set(project.file("icons/uikit.icns")) }
        }
    }
}

tasks
    .matching { it.name == "wasmJsProductionExecutableCompileSync" }
    .configureEach {
        mustRunAfter("wasmJsBrowserDevelopmentWebpack")
    }

if (System.getProperty("os.name") == "Linux") {
    tasks.register<Exec>("installLinuxDesktop") {
        group = "distribution"
        description = "Install the gallery, launcher and icon for the current Linux user."
        dependsOn("createDistributable")
        val app = layout.buildDirectory.dir("compose/binaries/main/app/uikit-gallery")
        commandLine("bash", "src/desktopMain/linux/install.sh", app.get().asFile)
    }
}
