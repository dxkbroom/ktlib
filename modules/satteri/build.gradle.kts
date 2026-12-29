import io.github.dxkbroom.rust.gradle.AndroidAbi
import java.util.Base64
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.testballoon)
    id("io.github.dxkbroom.rust-kmp")
    `maven-publish`
}

kotlin {
    jvmToolchain(17)
    jvm()
    android {
        namespace = "io.github.dxkbroom.satteri"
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
    js { nodejs() }
    wasmJs { nodejs() }
    linuxX64()
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
        named("androidHostTest") { dependencies { implementation(libs.junit4) } }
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

rust {
    crateDirectory = layout.projectDirectory.dir("rust")
    libraryName = "ktlib_satteri"
    jvm { features = setOf("jni") }
    android {
        features = setOf("jni")
        abis = setOf(AndroidAbi.Arm64V8a)
        minSdk = 28
        hostTestJni = true
    }
    native {
        cinteropName = "satteri"
        definitionFile = layout.projectDirectory.file("src/nativeInterop/cinterop/satteri.def")
        includeDirectories.from(layout.projectDirectory.dir("rust/include"))
        bindingsSource.from(layout.projectDirectory.dir("src/nativeBridge/kotlin"))
    }
    web {}
}

plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin> {
    project.the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().download = false
}

rootProject.plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin> {
    rootProject.the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().download = false
}

plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
    project.the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().download =
        false
}

rootProject.plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
    rootProject.the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().download =
        false
}

@CacheableTask
abstract class GenerateSatteriWebBridge : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val wasmFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val bridgeFile: RegularFileProperty

    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val bytes = wasmFile.get().asFile.readBytes()
        require(bytes.take(4) == listOf(0.toByte(), 97.toByte(), 115.toByte(), 109.toByte()))
        val bridge = bridgeFile.get().asFile.readText().trim()
        val tripleQuote = "\"\"\""
        require('$' !in bridge && tripleQuote !in bridge)
        val chunks = Base64.getEncoder().encodeToString(bytes).chunked(8192)
        val encoded = chunks.joinToString(",\n") { "    \"$it\"" }
        for ((sourceSet, type) in listOf("jsMain" to "dynamic", "wasmJsMain" to "JsAny")) {
            val destination = outputDirectory.dir(sourceSet).get().asFile
            destination.mkdirs()
            // JS IR may rename a Kotlin parameter that collides with an inner JavaScript name.
            // Invoke the JS factory directly instead of referencing Kotlin names inside js().
            val functions =
                if (sourceSet == "jsMain") {
                    """
                private fun createParser(base64: String): dynamic {
                    val factory: dynamic = js($tripleQuote$bridge$tripleQuote)
                    return factory(base64)
                }

                private fun invokeParser(parser: dynamic, op: Int, handle: Int, payload: String): String =
                    parser(op, handle, payload) as String
                """
                        .trimIndent()
                } else {
                    """
                private fun createParser(base64: String): JsAny =
                    js($tripleQuote$bridge(base64)$tripleQuote)

                private fun invokeParser(parser: JsAny, op: Int, handle: Int, payload: String): String =
                    js("parser(op, handle, payload)")
                """
                        .trimIndent()
                }
            destination
                .resolve("SatteriWebBridge.kt")
                .writeText(
                    """
                    package io.github.dxkbroom.satteri.internal

                    import kotlin.io.encoding.Base64

                    $functions

                    private val parser: $type by lazy {
                        arrayOf(
                    $encoded
                        ).joinToString("").let(::createParser)
                    }

                    internal actual fun arenaOp(op: Int, handle: Int, input: ByteArray): ByteArray {
                        val result = invokeParser(parser, op, handle, Base64.Default.encode(input))
                        return when (result.firstOrNull()) {
                            'O' -> Base64.Default.decode(result.drop(1))
                            'A' -> throw IllegalArgumentException(result.drop(1))
                            'I' -> throw IllegalStateException(result.drop(1))
                            else -> throw IllegalStateException("Invalid Satteri bridge response")
                        }
                    }
                """
                        .trimIndent(),
                )
        }
    }
}

val generateSatteriWebBridge =
    tasks.register<GenerateSatteriWebBridge>("generateSatteriWebBridge") {
        wasmFile.set(rust.artifacts.webWasm)
        bridgeFile.set(layout.projectDirectory.file("web/bridge.js"))
        outputDirectory.set(layout.buildDirectory.dir("generated/satteriWebBridge"))
    }

kotlin {
    sourceSets.named("jsMain") {
        kotlin.srcDir(
            generateSatteriWebBridge.flatMap { it.outputDirectory }.map { it.dir("jsMain") },
        )
    }
    sourceSets.named("wasmJsMain") {
        kotlin.srcDir(
            generateSatteriWebBridge.flatMap { it.outputDirectory }.map { it.dir("wasmJsMain") },
        )
    }
}
