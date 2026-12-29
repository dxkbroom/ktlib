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
        namespace = "io.github.dxkbroom.rustfixture"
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
    linuxX64()
    js { nodejs() }
    wasmJs { nodejs() }
    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
        named("androidHostTest") { dependencies { implementation(libs.junit4) } }
    }
}

rust {
    crateDirectory = layout.projectDirectory.dir("rust")
    libraryName = "checked_math_core"
    jvm { features = setOf("jni") }
    android {
        features = setOf("jni")
        abis = setOf(AndroidAbi.Arm64V8a)
        minSdk = 28
        hostTestJni = true
    }
    native {
        cinteropName = "math"
        definitionFile = layout.projectDirectory.file("src/nativeInterop/cinterop/math.def")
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
abstract class GenerateCheckedMathWeb : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val wasmFile: RegularFileProperty

    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val bytes = wasmFile.get().asFile.readBytes()
        require(bytes.take(4) == listOf(0.toByte(), 97.toByte(), 115.toByte(), 109.toByte()))
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val chunks = encoded.chunked(8192).joinToString(",\n") { "\"$it\"" }
        val factory =
            "(function(encoded){const text=atob(encoded);const bytes=new Uint8Array(text.length);for(let i=0;i<text.length;i++){bytes[i]=text.charCodeAt(i);}return new WebAssembly.Instance(new WebAssembly.Module(bytes)).exports.checked_square;})"
        for ((target, type) in listOf("jsMain" to "dynamic", "wasmJsMain" to "JsAny")) {
            val create =
                if (target == "jsMain") {
                    """
                    private fun create(encoded: String): dynamic {
                        val factory: dynamic = js("$factory")
                        return factory(encoded)
                    }
                    private fun invoke(square: dynamic, value: Int): Int = square(value) as Int
                    """
                        .trimIndent()
                } else {
                    """
                    private fun create(encoded: String): JsAny = js("$factory(encoded)")
                    private fun invoke(square: JsAny, value: Int): Int = js("square(value)")
                    """
                        .trimIndent()
                }
            val destination = outputDirectory.dir(target).get().asFile
            destination.mkdirs()
            destination
                .resolve("CheckedMathWeb.kt")
                .writeText(
                    """
                    package io.github.dxkbroom.rustfixture

                    $create

                    private val square: $type by lazy {
                        arrayOf(
                            $chunks
                        ).joinToString("").let(::create)
                    }

                    internal actual fun rawSquare(value: Int): Int = invoke(square, value)
                    """
                        .trimIndent(),
                )
        }
    }
}

val generateCheckedMathWeb =
    tasks.register<GenerateCheckedMathWeb>("generateCheckedMathWeb") {
        wasmFile.set(rust.artifacts.webWasm)
        outputDirectory.set(layout.buildDirectory.dir("generated/checkedMathWeb"))
    }

kotlin {
    sourceSets.named("jsMain") {
        kotlin.srcDir(
            generateCheckedMathWeb.flatMap { it.outputDirectory }.map { it.dir("jsMain") },
        )
    }
    sourceSets.named("wasmJsMain") {
        kotlin.srcDir(
            generateCheckedMathWeb.flatMap { it.outputDirectory }.map { it.dir("wasmJsMain") },
        )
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
