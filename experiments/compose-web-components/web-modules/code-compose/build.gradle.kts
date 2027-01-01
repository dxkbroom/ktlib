plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    wasmJs { browser() }
    sourceSets {
        commonMain {
            kotlin.srcDir("../../../../ui/code-compose/src/commonMain/kotlin")
            dependencies {
                api(project(":lumis"))
                api(project(":uikit"))
                api(libs.compose.mp.runtime)
                api(libs.compose.mp.ui)
                api(libs.compose.mp.foundation)
                api(libs.icons.lucide)
                implementation(libs.coroutines.core)
            }
        }
    }
}
