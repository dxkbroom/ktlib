import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import java.io.File
import java.util.Base64
import javax.inject.Inject
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.Test
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.testballoon)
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
    }
    js { nodejs() }
    wasmJs { nodejs() }
    linuxX64()
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies { implementation(libs.serialization.json) }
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

val rustCargoTarget = layout.buildDirectory.dir("cargo")
val wasmCargoTarget = rustCargoTarget
val satteriWasmBinary = wasmCargoTarget.map {
    it.file("wasm32-unknown-unknown/release/ktlib_satteri.wasm")
}
val buildSatteriWasm =
    tasks.register<Exec>("buildSatteriWasm") {
        workingDir(layout.projectDirectory.dir("rust"))
        inputs.files(
            fileTree("rust") { include("Cargo.toml", "Cargo.lock", "src/**", "include/**") },
        )
        outputs.file(satteriWasmBinary)
        environment("CARGO_TARGET_DIR", wasmCargoTarget.get().asFile.absolutePath)
        commandLine(
            providers.environmentVariable("CARGO").orElse("cargo").get(),
            "build",
            "--locked",
            "--release",
            "--target",
            "wasm32-unknown-unknown",
        )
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

@DisableCachingByDefault(because = "Rust native outputs depend on the locally installed toolchain")
abstract class BuildSatteriJni : DefaultTask() {
    @get:Inject abstract val execOperations: ExecOperations
    @get:Internal abstract val crateDirectory: DirectoryProperty
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val crateInputs: ConfigurableFileCollection
    @get:Input abstract val cargoExecutable: Property<String>
    @get:Input abstract val targetTriple: Property<String>
    @get:Input abstract val sourceLibrary: Property<String>
    @get:Input abstract val relativeOutput: Property<String>
    @get:Input abstract val ndkHome: Property<String>
    @get:Internal abstract val cargoTargetDirectory: DirectoryProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun buildLibrary() {
        val triple = targetTriple.get()
        val cargoTarget = cargoTargetDirectory.get().asFile
        val crate = crateDirectory.get().asFile
        execOperations.exec {
            workingDir(crate)
            environment("CARGO_TARGET_DIR", cargoTarget.absolutePath)
            val args =
                mutableListOf(
                    cargoExecutable.get(),
                    "build",
                    "--locked",
                    "--release",
                    "--features",
                    "jni",
                )
            if (triple.isNotEmpty()) {
                args += listOf("--target", triple)
                require(triple == "aarch64-linux-android") {
                    "Unsupported JNI cross target: $triple"
                }
                val host = System.getProperty("os.name").lowercase()
                val ndkTag =
                    when {
                        host.contains("mac") -> "darwin-x86_64"
                        host.contains("linux") -> "linux-x86_64"
                        host.contains("windows") -> "windows-x86_64"
                        else -> error("Unsupported NDK host: $host")
                    }
                val suffix = if (host.contains("windows")) ".cmd" else ""
                require(ndkHome.get().isNotBlank()) {
                    "Set ANDROID_NDK_HOME to Android NDK r29 (or compatible installed NDK)."
                }
                val bin = File(ndkHome.get(), "toolchains/llvm/prebuilt/$ndkTag/bin")
                val linker = File(bin, "aarch64-linux-android28-clang$suffix")
                require(linker.isFile) { "Android NDK linker missing: $linker" }
                environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", linker.absolutePath)
                environment("CC_aarch64_linux_android", linker.absolutePath)
                environment(
                    "AR_aarch64_linux_android",
                    File(bin, if (host.contains("windows")) "llvm-ar.exe" else "llvm-ar")
                        .absolutePath,
                )
                environment(
                    "CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS",
                    "-Clink-arg=-Wl,-z,max-page-size=16384",
                )
            }
            commandLine(args)
        }
        val releaseDirectory =
            if (triple.isEmpty()) cargoTarget.resolve("release")
            else cargoTarget.resolve("$triple/release")
        val source = releaseDirectory.resolve(sourceLibrary.get())
        require(source.isFile) { "Cargo JNI output missing: $source" }
        val destination = outputDirectory.file(relativeOutput.get()).get().asFile
        destination.parentFile.mkdirs()
        source.copyTo(destination, overwrite = true)
    }
}

val jvmHostOs =
    when {
        System.getProperty("os.name").lowercase().contains("mac") -> "macos"
        System.getProperty("os.name").lowercase().contains("linux") -> "linux"
        System.getProperty("os.name").lowercase().contains("windows") -> "windows"
        else -> error("Unsupported Satteri JVM host OS")
    }
val jvmHostArch =
    when (System.getProperty("os.arch").lowercase()) {
        "amd64",
        "x86_64" -> "x86_64"
        "aarch64",
        "arm64" -> "aarch64"
        else -> error("Unsupported Satteri JVM host architecture")
    }
val jvmHostLibrary = System.mapLibraryName("ktlib_satteri")
val jvmResourceDirectory = "native/$jvmHostOs-$jvmHostArch"

val buildSatteriJvmJni =
    tasks.register<BuildSatteriJni>("buildSatteriJvmJni") {
        crateDirectory.set(layout.projectDirectory.dir("rust"))
        crateInputs.from(fileTree("rust") { exclude("target/**", ".git/**") })
        cargoExecutable.set(providers.environmentVariable("CARGO").orElse("cargo"))
        targetTriple.set("")
        sourceLibrary.set(jvmHostLibrary)
        relativeOutput.set("$jvmResourceDirectory/$jvmHostLibrary")
        ndkHome.set("")
        cargoTargetDirectory.set(rustCargoTarget)
        outputDirectory.set(layout.buildDirectory.dir("generated/satteri/jvm"))
    }

val buildSatteriAndroidJni =
    tasks.register<BuildSatteriJni>("buildSatteriAndroidJni") {
        crateDirectory.set(layout.projectDirectory.dir("rust"))
        crateInputs.from(fileTree("rust") { exclude("target/**", ".git/**") })
        cargoExecutable.set(providers.environmentVariable("CARGO").orElse("cargo"))
        targetTriple.set("aarch64-linux-android")
        sourceLibrary.set("libktlib_satteri.so")
        relativeOutput.set("arm64-v8a/libktlib_satteri.so")
        ndkHome.set(
            providers
                .environmentVariable("ANDROID_NDK_HOME")
                .orElse(providers.environmentVariable("ANDROID_NDK_ROOT"))
                .orElse(""),
        )
        cargoTargetDirectory.set(rustCargoTarget)
        outputDirectory.set(layout.buildDirectory.dir("generated/satteri/android"))
    }

kotlin {
    sourceSets.named("jvmMain") {
        resources.srcDir(buildSatteriJvmJni.flatMap { it.outputDirectory })
    }
    android {
        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
    }
}

extensions.getByType<KotlinMultiplatformAndroidComponentsExtension>().onVariants { variant ->
    requireNotNull(variant.sources.jniLibs) { "AGP KMP variant has no JNI source directory API" }
        .addGeneratedSourceDirectory(buildSatteriAndroidJni, BuildSatteriJni::outputDirectory)
}

tasks
    .withType<Test>()
    .matching { it.name.contains("android", ignoreCase = true) }
    .configureEach {
        dependsOn(buildSatteriJvmJni)
        systemProperty(
            "java.library.path",
            buildSatteriJvmJni
                .flatMap { it.outputDirectory }
                .get()
                .dir(jvmResourceDirectory)
                .asFile
                .absolutePath,
        )
    }

val rustProject = layout.projectDirectory.dir("rust")
val nativeArchiveRoot = rustCargoTarget
val nativeDefTemplate = layout.projectDirectory.file("src/nativeInterop/cinterop/satteri.def")
val hostOs = providers.systemProperty("os.name")
val hostArch = providers.systemProperty("os.arch")
val rustTargets =
    mapOf(
        "linuxX64" to "x86_64-unknown-linux-gnu",
        "iosArm64" to "aarch64-apple-ios",
        "iosSimulatorArm64" to "aarch64-apple-ios-sim",
    )

kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        val targetName = name
        val rustTarget = rustTargets[targetName] ?: return@configureEach
        val capitalized = targetName.replaceFirstChar { it.uppercase() }
        val targetArchiveRoot = nativeArchiveRoot
        val archiveDirectory = targetArchiveRoot.map { it.dir("$rustTarget/release") }
        val archive = archiveDirectory.map { it.file("libktlib_satteri.a") }
        val generatedDefinition =
            layout.buildDirectory.file("generated/cinterop/$targetName/satteri.def")

        val cargoBuild =
            tasks.register<Exec>("buildSatteriRust$capitalized") {
                workingDir(rustProject)
                inputs.files(
                    fileTree(rustProject) {
                        include("Cargo.toml", "Cargo.lock", "src/**", "include/**", "build.rs")
                    },
                )
                inputs.property("rustTarget", rustTarget)
                outputs.file(archive)
                environment("CARGO_TARGET_DIR", targetArchiveRoot.get().asFile.absolutePath)
                commandLine(
                    providers.environmentVariable("CARGO").orElse("cargo").get(),
                    "rustc",
                    "--locked",
                    "--release",
                    "--lib",
                    "--target",
                    rustTarget,
                    "--crate-type",
                    "staticlib",
                )
                doFirst {
                    val os = hostOs.get()
                    val arch = hostArch.get()
                    check(
                        when (targetName) {
                            "linuxX64" -> os.startsWith("Linux") && arch in setOf("amd64", "x86_64")
                            else -> os.startsWith("Mac") && arch in setOf("aarch64", "arm64")
                        },
                    ) {
                        "Satteri native $targetName requires its matching build host (Linux x64 or Apple Silicon macOS)"
                    }
                }
            }

        val generateDefinition =
            tasks.register("generateSatteriDef$capitalized") {
                dependsOn(cargoBuild)
                inputs.file(nativeDefTemplate)
                inputs.file(archive)
                outputs.file(generatedDefinition)
                doLast {
                    val file = generatedDefinition.get().asFile
                    file.parentFile.mkdirs()
                    val libraries = archiveDirectory.get().asFile.absolutePath.replace("\\", "/")
                    file.writeText(
                        nativeDefTemplate.asFile.readText() + "\nlibraryPaths = \"$libraries\"\n",
                    )
                }
            }

        // Compile one shared actual separately in each platform's main source set;
        // no cinterop commonization of Apple and Linux stubs is required.
        compilations.getByName("main").apply {
            defaultSourceSet.kotlin.srcDir("src/nativeBridge/kotlin")
            val interop =
                cinterops.create("satteri") {
                    definitionFile.set(generatedDefinition)
                    includeDirs.allHeaders(rustProject.dir("include").asFile)
                }
            tasks
                .matching { it.name == interop.interopProcessingTaskName }
                .configureEach {
                    dependsOn(generateDefinition)
                    inputs.file(archive)
                    inputs.file(rustProject.file("include/ktlib_satteri.h"))
                }
        }
    }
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
        dependsOn("buildSatteriWasm") // Replace with actual Cargo producer task.
        wasmFile.set(satteriWasmBinary)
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
