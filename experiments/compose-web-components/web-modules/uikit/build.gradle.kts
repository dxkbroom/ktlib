plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    wasmJs { browser() }
    sourceSets {
        commonMain {
            kotlin.srcDir("../../../../ui/uikit/src/commonMain/kotlin")
            dependencies {
                api(libs.compose.mp.runtime)
                api(libs.compose.mp.ui)
                api(libs.compose.mp.foundation)
                api(libs.icons.lucide)
                implementation(libs.compose.mp.resources)
                implementation(libs.serialization.json)
                implementation(libs.coroutines.core)
            }
        }
        wasmJsMain { kotlin.srcDir("../../../../ui/uikit/src/wasmJsMain/kotlin") }
    }
}

compose.resources {
    packageOfResClass = "io.github.dxkbroom.uikit.resources"
    customDirectory("commonMain", layout.dir(provider { file("../../../../ui/uikit/src/commonMain/composeResources") }))
}
