plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.testballoon)
    `maven-publish`
}

version = "0.1.0"

kotlin {
    jvmToolchain(17)
    jvm()
    android {
        namespace = "io.github.dxkbroom.uikit"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 28
        androidResources.enable = true
        withHostTestBuilder { sourceSetTreeName = "test" }
    }
    wasmJs { browser() }
    if (System.getProperty("os.name").startsWith("Mac", ignoreCase = true)) {
        iosArm64()
        iosSimulatorArm64()
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.compose.mp.runtime)
            api(libs.compose.mp.ui)
            api(libs.compose.mp.foundation)
            api(libs.icons.lucide)
            implementation(libs.compose.mp.resources)
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
            implementation(libs.coroutines.test)
        }
        named("androidHostTest") {
            dependencies { implementation(libs.junit4) }
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.dxkbroom.uikit.resources"
}

publishing {
    repositories {
        maven {
            name = "smoke"
            url = rootProject.layout.buildDirectory.dir("maven-repo").get().asFile.toURI()
        }
    }
}
