import io.github.dxkbroom.spike.GenerateLumisFeatures
import io.github.dxkbroom.spike.KtlibFeatures
import io.github.dxkbroom.spike.LumisCatalog

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    id("io.github.dxkbroom.rust-kmp")
}

val consumer = evaluationDependsOn(":kotlin-blood-app")
val selection = consumer.extensions.getByType<KtlibFeatures>().lumis.resolve()
val original = rootProject.layout.projectDirectory.dir("../../core/lumis")
val generated = tasks.register<GenerateLumisFeatures>("generateLumisFeatures") {
    languages.set(selection.languages)
    themes.set(selection.themes)
    bridgeTemplate.set(original.file("src/wasmJsMain/kotlin/Bridge.web.kt"))
    commonOutput.set(layout.buildDirectory.dir("consumer-features/generated/lumis/common"))
    webOutput.set(layout.buildDirectory.dir("consumer-features/generated/lumis/web"))
}

kotlin {
    jvmToolchain(17)
    jvm()
    android {
        namespace = "io.github.dxkbroom.lumis"
        compileSdk = 36
        minSdk = 28
        optimization {
            consumerKeepRules.apply {
                publish = true
                file(original.file("consumer-rules.pro"))
            }
        }
    }
    wasmJs { browser() }
    sourceSets {
        commonMain {
            kotlin.srcDir(original.dir("src/commonMain/kotlin"))
            kotlin.exclude("**/PackagedLumis.kt")
            kotlin.srcDir(generated.flatMap { it.commonOutput })
            dependencies {
                implementation(libs.serialization.json)
                implementation(libs.coroutines.core)
            }
        }
        jvmMain {
            kotlin.srcDir(original.dir("src/jvmMain/kotlin"))
            kotlin.srcDir(original.dir("src/jniBridge/kotlin"))
        }
        androidMain {
            kotlin.srcDir(original.dir("src/androidMain/kotlin"))
            kotlin.srcDir(original.dir("src/jniBridge/kotlin"))
        }
        wasmJsMain {
            kotlin.srcDir(generated.flatMap { it.webOutput })
            dependencies {
                npm("@lumis-sh/lumis", "0.10.15")
                if (selection.themes.isNotEmpty()) npm("@lumis-sh/themes", "0.4.10")
                for (id in selection.languages) {
                    npm("@lumis-sh/wasm-$id", LumisCatalog.languages.getValue(id))
                }
            }
        }
    }
}

rust {
    crateDirectory.set(original.dir("rust"))
    libraryName.set("ktlib_lumis")
    noDefaultFeatures.set(true)
    features.set(selection.cargoFeatures)
    jvm { features.set(setOf("jni")) }
    android { features.set(setOf("jni")) }
}
