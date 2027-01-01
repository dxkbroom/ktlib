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
        namespace = "io.github.dxkbroom.code.explorer"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 28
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
            implementation(project(":modules:uikit"))
            api(project(":modules:code-compose"))
            api(libs.ktor.client.core)
            implementation(libs.serialization.json)
            api(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
            implementation(libs.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        for (name in listOf("jvmMain", "androidMain")) {
            named(name) { kotlin.srcDir("src/jvmAndAndroidMain/kotlin") }
        }
        named("androidHostTest") {
            dependencies { implementation(libs.junit4) }
        }
    }
}

publishing {
    repositories {
        maven {
            name = "smoke"
            url = rootProject.layout.buildDirectory.dir("maven-repo").get().asFile.toURI()
        }
    }
}
