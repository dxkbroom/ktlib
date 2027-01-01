plugins { alias(libs.plugins.kotlin.multiplatform) }

kotlin {
    wasmJs { browser() }
    sourceSets {
        commonMain {
            kotlin.srcDir("../../../../core/lumis/src/commonMain/kotlin")
            dependencies {
                implementation(libs.serialization.json)
                implementation(libs.coroutines.core)
            }
        }
        wasmJsMain {
            kotlin.srcDir("../../../../core/lumis/src/wasmJsMain/kotlin")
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
