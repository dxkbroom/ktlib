import io.github.dxkbroom.rust.gradle.AndroidAbi
import io.github.dxkbroom.rust.gradle.RustTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.testballoon)
    id("io.github.dxkbroom.rust-kmp")
    `maven-publish`
}

version = "0.1.0"

kotlin {
    jvmToolchain(17)
    jvm()
    android {
        namespace = "io.github.dxkbroom.lumis"
        compileSdk = 36
        minSdk = 28
        withHostTestBuilder { sourceSetTreeName = "test" }
        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
    }
    js {
        useEsModules()
        nodejs()
    }
    wasmJs { nodejs() }
    if (RustTarget.host() == RustTarget.LinuxX64) linuxX64()
    if (System.getProperty("os.name").startsWith("Mac", ignoreCase = true)) {
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
            implementation(libs.coroutines.test)
        }
        named("androidHostTest") { dependencies { implementation(libs.junit4) } }
        for (name in listOf("jvmMain", "androidMain")) {
            named(name) { kotlin.srcDir("src/jniBridge/kotlin") }
        }
        for (name in listOf("jsMain", "wasmJsMain")) {
            named(name) {
                dependencies {
                    npm("@lumis-sh/lumis", "0.10.15")
                    npm("@lumis-sh/themes", "0.4.10")
                    npm("@lumis-sh/wasm-bash", "0.26.9")
                    npm("@lumis-sh/wasm-blood", "0.26.0")
                    npm("@lumis-sh/wasm-css", "0.26.7")
                    npm("@lumis-sh/wasm-go", "0.26.7")
                    npm("@lumis-sh/wasm-html", "0.26.8")
                    npm("@lumis-sh/wasm-java", "0.26.6")
                    npm("@lumis-sh/wasm-javascript", "0.26.8")
                    npm("@lumis-sh/wasm-json", "0.26.8")
                    npm("@lumis-sh/wasm-kotlin", "0.26.8")
                    npm("@lumis-sh/wasm-lua", "0.26.6")
                    npm("@lumis-sh/wasm-markdown", "0.26.6")
                    npm("@lumis-sh/wasm-python", "0.26.8")
                    npm("@lumis-sh/wasm-rust", "0.26.8")
                    npm("@lumis-sh/wasm-toml", "0.26.5")
                    npm("@lumis-sh/wasm-tsx", "0.26.7")
                    npm("@lumis-sh/wasm-typescript", "0.26.7")
                    npm("@lumis-sh/wasm-yaml", "0.26.6")
                }
            }
        }
    }
}

rust {
    crateDirectory = layout.projectDirectory.dir("rust")
    libraryName = "ktlib_lumis"
    jvm { features = setOf("jni") }
    android {
        features = setOf("jni")
        abis = setOf(AndroidAbi.Arm64V8a)
        minSdk = 28
        hostTestJni = true
    }
    if (
        kotlin.targets.any {
            it.platformType == org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.native
        }
    ) {
        native {
            cinteropName = "lumis"
            definitionFile = layout.projectDirectory.file("src/nativeInterop/cinterop/lumis.def")
            includeDirectories.from(layout.projectDirectory.dir("rust/include"))
            bindingsSource.from(layout.projectDirectory.dir("src/nativeBridge/kotlin"))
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
