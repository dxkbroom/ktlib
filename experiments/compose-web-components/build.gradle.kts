plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    wasmJs {
        browser()
        binaries.executable()
    }
    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.mp.runtime)
            implementation(libs.compose.mp.foundation)
            implementation(libs.compose.mp.ui)
            implementation(libs.compose.mp.material3)
            implementation(project(":code-compose"))
            implementation(libs.coroutines.core)
        }
    }
}

tasks.register<Sync>("prepareVite") {
    group = "build"
    description = "Compile Kotlin/Wasm and prepare its resources for Vite."
    dependsOn("wasmJsProductionExecutableCompileSync", "kotlinWasmNpmInstall")
    from(layout.buildDirectory.dir("wasm/packages/compose-web-components/kotlin/composeResources")) {
        into("composeResources")
    }
    into(layout.buildDirectory.dir("vite-public"))
}
