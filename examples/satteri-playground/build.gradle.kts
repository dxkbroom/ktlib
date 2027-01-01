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
        namespace = "io.github.dxkbroom.examples.satteri.playground.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 28
        withHostTestBuilder { sourceSetTreeName = "test" }
    }
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "satteri-playground.js" }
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
            implementation(project(":modules:satteri-compose"))
            implementation(project(":modules:satteri-code"))
            implementation(project(":modules:uikit"))
            implementation(libs.compose.mp.runtime)
            implementation(libs.coroutines.core)
            implementation(libs.ktor.client.core)
            implementation(libs.serialization.json)
            implementation(libs.compose.mp.foundation)
            implementation(libs.compose.mp.ui)
            implementation(libs.compose.mp.material3)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
            implementation(libs.ktor.client.mock)
        }
        named("desktopMain") {
            kotlin.srcDir("src/jvmReaderMain/kotlin")
            dependencies {
                implementation(libs.compose.mp.ui)
                implementation(libs.ktor.client.okhttp)
            }
        }
        named("androidMain") {
            kotlin.srcDir("src/jvmReaderMain/kotlin")
            dependencies { implementation(libs.ktor.client.okhttp) }
        }
        named("wasmJsMain") { dependencies { implementation(libs.ktor.client.js) } }
        matching { it.name == "iosMain" }
            .configureEach {
                dependencies { implementation(libs.ktor.client.darwin) }
            }
        named("androidHostTest") {
            dependencies { implementation(libs.junit4) }
        }
    }
}

compose.desktop {
    application {
        mainClass = "satteri.playground"
        nativeDistributions {
            packageName = "satteri-playground"
            packageVersion = "0.4.0"
            linux { iconFile.set(project.file("src/desktopMain/resources/satteri.png")) }
            windows { iconFile.set(project.file("icons/satteri.ico")) }
            macOS { iconFile.set(project.file("icons/satteri.icns")) }
        }
    }
}

// Both Wasm variants stage their JS and Wasm files in the same Kotlin package directory.
tasks
    .matching { it.name == "wasmJsProductionExecutableCompileSync" }
    .configureEach {
        mustRunAfter("wasmJsBrowserDevelopmentWebpack")
    }

if (System.getProperty("os.name") == "Linux") {
    tasks.register<Exec>("installLinuxDesktop") {
        group = "distribution"
        description = "Install the playground, launcher and icon for the current Linux user."
        dependsOn("createDistributable")
        val app = layout.buildDirectory.dir("compose/binaries/main/app/satteri-playground")
        commandLine("bash", "src/desktopMain/linux/install.sh", app.get().asFile)
    }
}
