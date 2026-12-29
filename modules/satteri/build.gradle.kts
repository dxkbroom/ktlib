import io.github.dxkbroom.rust.gradle.AndroidAbi
import io.github.dxkbroom.rust.gradle.CargoBuild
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

version = "0.2.0"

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
        commonMain.dependencies { api(libs.serialization.json) }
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

@CacheableTask
abstract class GenerateSatteriBindings : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val operationsFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val flagsFile: RegularFileProperty

    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    private data class Operation(val name: String, val args: List<String>) {
        val kotlinName: String
            get() =
                name.split('_').let { parts ->
                    parts.first() +
                        parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
                }

        fun signature(): String =
            args.joinToString(", ") { arg ->
                "$arg: " + if (arg == "input" || arg == "options") "ByteArray" else "Int"
            }

        fun nativeCall(): String {
            val arguments =
                args.flatMap { arg ->
                    if (arg == "input" || arg == "options") listOf("${arg}Ptr", "${arg}Len")
                    else listOf("$arg.toUInt()")
                } + listOf("outLen", "status")
            var expression = "ktlib_satteri_$name(${arguments.joinToString(", ")})"
            for (arg in args.asReversed().filter { it == "input" || it == "options" }) {
                expression = "withNativeBytes($arg) { ${arg}Ptr, ${arg}Len -> $expression }"
            }
            return "callNative { outLen, status -> $expression }"
        }
    }

    @TaskAction
    fun generate() {
        val operations =
            operationsFile
                .get()
                .asFile
                .readLines()
                .filter { it.isNotBlank() && !it.startsWith('#') }
                .drop(1)
                .map { line ->
                    val fields = line.split('\t', limit = 2)
                    val name = fields[0]
                    val args =
                        fields.getOrElse(1) { "" }.split(Regex("[, ]+")).filter(String::isNotBlank)
                    require(name.matches(Regex("[a-z_]+")))
                    require(
                        args.all { it in setOf("handle", "input", "flags", "options") } &&
                            args.distinct() == args,
                    )
                    Operation(name, args)
                }
        require(
            operations.isNotEmpty() &&
                operations.map { it.name }.distinct().size == operations.size,
        )
        val flags =
            flagsFile
                .get()
                .asFile
                .readLines()
                .filter { it.isNotBlank() && !it.startsWith('#') }
                .drop(1)
                .map { line ->
                    val (name, bit) = line.split('\t')
                    require(name.matches(Regex("[A-Z][A-Z0-9_]*")))
                    val value = bit.toInt()
                    require(value in 0..31)
                    "    const val $name: Int = ${1 shl value}"
                }
        val header =
            "// Generated from the Rust ABI descriptors. Do not edit.\npackage io.github.dxkbroom.satteri.internal\n\n"
        fun write(sourceSet: String, content: String) {
            val dir = outputDirectory.dir(sourceSet).get().asFile
            dir.mkdirs()
            dir.resolve("SatteriBindings.kt").writeText(header + content + "\n")
        }
        write(
            "commonMain",
            buildString {
                appendLine("internal interface ArenaBinding {")
                operations.forEach {
                    appendLine("    fun ${it.kotlinName}(${it.signature()}): ByteArray")
                }
                appendLine("}")
                appendLine()
                appendLine("internal expect val nativeBinding: ArenaBinding")
                appendLine()
                appendLine("internal object ParseFlags {")
                flags.forEach { appendLine(it) }
                appendLine("}")
            },
        )
        for (sourceSet in listOf("jvmMain", "androidMain")) {
            write(
                sourceSet,
                buildString {
                    appendLine("internal object NativeSatteri {")
                    appendLine("    init { loadNativeSatteri() }")
                    operations.forEach {
                        appendLine(
                            "    @JvmStatic external fun ${it.kotlinName}(${it.signature()}): ByteArray",
                        )
                    }
                    appendLine("}")
                    appendLine()
                    appendLine(
                        "internal actual val nativeBinding: ArenaBinding = object : ArenaBinding {",
                    )
                    operations.forEach {
                        appendLine(
                            "    override fun ${it.kotlinName}(${it.signature()}): ByteArray = NativeSatteri.${it.kotlinName}(${it.args.joinToString(", ")})",
                        )
                    }
                    appendLine("}")
                },
            )
        }
        write(
            "nativeBridge",
            buildString {
                operations.forEach {
                    appendLine(
                        "import io.github.dxkbroom.satteri.internal.cinterop.ktlib_satteri_${it.name}",
                    )
                }
                appendLine("import kotlinx.cinterop.ExperimentalForeignApi")
                appendLine()
                appendLine("@OptIn(ExperimentalForeignApi::class)")
                appendLine(
                    "internal actual val nativeBinding: ArenaBinding = object : ArenaBinding {",
                )
                operations.forEach {
                    appendLine(
                        "    override fun ${it.kotlinName}(${it.signature()}): ByteArray = ${it.nativeCall()}",
                    )
                }
                appendLine("}")
            },
        )
    }
}

val generateSatteriBindings =
    tasks.register<GenerateSatteriBindings>("generateSatteriBindings") {
        operationsFile.set(layout.projectDirectory.file("rust/operations.tsv"))
        flagsFile.set(layout.projectDirectory.file("rust/parse-options.tsv"))
        outputDirectory.set(layout.buildDirectory.dir("generated/satteriBindings"))
    }

// AGP scans sibling baselineProfiles under the generated Android source root
// during AAR packaging, even though the binding generator creates Kotlin only.
// Register the producer dependency explicitly for Gradle task validation.
tasks
    .matching { it.name == "prepareAndroidMainArtProfile" }
    .configureEach {
        dependsOn(generateSatteriBindings)
    }

kotlin {
    for (name in listOf("commonMain", "jvmMain", "androidMain")) {
        sourceSets.named(name) {
            kotlin.srcDir(
                files(layout.buildDirectory.dir("generated/satteriBindings/$name"))
                    .builtBy(generateSatteriBindings),
            )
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
        bindingsSource.from(
            files(layout.buildDirectory.dir("generated/satteriBindings/nativeBridge"))
                .builtBy(generateSatteriBindings),
        )
    }
    web {}
}

// Test-only host JNI artifact. This variant is not part of the library's published components
// or Android runtime classpath, and resolves the current host's actual Cargo output.
val androidHostJni = configurations.consumable("androidHostJni")
val cargoHostJni = tasks.named<CargoBuild>("cargoBuildJvm")

artifacts.add(androidHostJni.name, cargoHostJni.flatMap { it.artifactFile }) {
    builtBy(cargoHostJni)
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

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val operationsFile: RegularFileProperty

    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val bytes = wasmFile.get().asFile.readBytes()
        require(bytes.take(4) == listOf(0.toByte(), 97.toByte(), 115.toByte(), 109.toByte()))
        val bridge = bridgeFile.get().asFile.readText().trim()
        val tripleQuote = "\"\"\""
        require('$' !in bridge && tripleQuote !in bridge)
        val rows = operationsFile.get().asFile.readLines()
        require(rows.firstOrNull() == "name\targs") { "Invalid Satteri operations header" }
        val operations =
            rows
                .drop(1)
                .filter { it.isNotBlank() }
                .map { row ->
                    val (name, arguments) = row.split('\t').also { require(it.size == 2) }
                    require(name.matches(Regex("[a-z]+(?:_[a-z]+)*")))
                    val kotlinName =
                        name.split('_').let { segments ->
                            segments.first() +
                                segments.drop(1).joinToString("") {
                                    it.replaceFirstChar(Char::uppercase)
                                }
                        }
                    val args = arguments.split(',')
                    require(args.all { it in setOf("input", "options", "handle", "flags") })
                    require(args.size == args.distinct().size)
                    Triple(name, kotlinName, args)
                }
        require(operations.map { it.first }.distinct().size == operations.size)
        val descriptors =
            operations.joinToString(",", "[", "]") { (name, kotlinName, args) ->
                "[\"$name\",\"$kotlinName\",${args.joinToString(",", "[", "]") { "\"$it\"" }}]"
            }
        fun isBytes(arg: String) = arg == "input" || arg == "options"
        fun parameters(args: List<String>, byteType: String) =
            args.joinToString(", ") {
                "$it: ${if (isBytes(it)) byteType else "Int"}"
            }
        val chunks = Base64.getEncoder().encodeToString(bytes).chunked(8192)
        val encoded = chunks.joinToString(",\n") { "    \"$it\"" }
        for ((sourceSet, type) in listOf("jsMain" to "dynamic", "wasmJsMain" to "JsAny")) {
            val destination = outputDirectory.dir(sourceSet).get().asFile
            destination.mkdirs()
            val isJs = sourceSet == "jsMain"
            val functions =
                if (isJs) {
                    """
                private fun createParser(base64: String): dynamic {
                    val factory: dynamic = js($tripleQuote$bridge$tripleQuote)
                    return factory(base64, js($tripleQuote$descriptors$tripleQuote))
                }

                private fun unpack(result: dynamic): ByteArray = when (result.status as Int) {
                    0 -> {
                        val bytes: Any? = result.bytes
                        bytes.unsafeCast<ByteArray>()
                    }
                    1 -> throw IllegalArgumentException(result.message as String)
                    2 -> throw IllegalStateException(result.message as String)
                    else -> error("Invalid Satteri bridge response")
                }
                """
                        .trimIndent()
                } else {
                    """
                private fun createParser(base64: String): JsAny =
                    js($tripleQuote$bridge(base64, $descriptors)$tripleQuote)

                private fun allocateBytes(size: Int): JsAny = js("new Int8Array(size)")
                private fun putByte(array: JsAny, index: Int, value: Int): Unit = js("array[index] = value")
                private fun arraySize(array: JsAny): Int = js("array.length")
                private fun getByte(array: JsAny, index: Int): Int = js("array[index]")
                private fun status(result: JsAny): Int = js("result.status")
                private fun message(result: JsAny): String = js("result.message")
                private fun resultBytes(result: JsAny): JsAny = js("result.bytes")

                private fun ByteArray.toJsBytes(): JsAny {
                    val bytes = allocateBytes(size)
                    for (index in indices) putByte(bytes, index, this[index].toInt())
                    return bytes
                }

                private fun unpack(result: JsAny): ByteArray = when (status(result)) {
                    0 -> {
                        val bytes = resultBytes(result)
                        ByteArray(arraySize(bytes)) { getByte(bytes, it).toByte() }
                    }
                    1 -> throw IllegalArgumentException(message(result))
                    2 -> throw IllegalStateException(message(result))
                    else -> error("Invalid Satteri bridge response")
                }
                """
                        .trimIndent() +
                        "\n\n" +
                        operations.joinToString("\n\n") { (_, kotlinName, args) ->
                            val invoke = "invoke" + kotlinName.replaceFirstChar(Char::uppercase)
                            "private fun $invoke(parser: JsAny, ${parameters(args, "JsAny")}): JsAny =\n" +
                                "    js(\"parser.$kotlinName(${args.joinToString(", ")})\")"
                        }
                }
            val implementations =
                operations.joinToString("\n\n") { (_, kotlinName, args) ->
                    val invoke =
                        if (isJs) {
                            "parser.$kotlinName(${args.joinToString(", ")})"
                        } else {
                            "invoke${kotlinName.replaceFirstChar(Char::uppercase)}(parser, ${args.joinToString(", ") { if (isBytes(it)) "$it.toJsBytes()" else it }})"
                        }
                    "    override fun $kotlinName(${parameters(args, "ByteArray")}): ByteArray =\n        unpack($invoke)"
                }
            destination
                .resolve("SatteriWebBridge.kt")
                .writeText(
                    """
                package io.github.dxkbroom.satteri.internal

                $functions

                private val parser: $type by lazy {
                    arrayOf(
                $encoded
                    ).joinToString("").let(::createParser)
                }

                internal actual val nativeBinding: ArenaBinding = object : ArenaBinding {
                $implementations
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
        operationsFile.set(layout.projectDirectory.file("rust/operations.tsv"))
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
