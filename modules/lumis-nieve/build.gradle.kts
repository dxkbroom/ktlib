import io.github.dxkbroom.rust.gradle.AndroidAbi
import io.github.dxkbroom.rust.gradle.RustTarget
import java.util.Base64
import java.util.zip.GZIPInputStream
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

version = "0.1.0"

kotlin {
    jvmToolchain(17)
    jvm()
    android {
        namespace = "io.github.dxkbroom.lumis.nieve"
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
            api(project(":modules:lumis"))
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
                    npm("web-tree-sitter", "0.27.3")
                }
            }
        }
    }
}

rust {
    crateDirectory = layout.projectDirectory.dir("rust")
    libraryName = "ktlib_lumis_nieve"
    additionalInputs.from(
        layout.projectDirectory.dir("grammar"),
        layout.projectDirectory.dir("queries"),
    )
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
            cinteropName = "lumisNieve"
            definitionFile = layout.projectDirectory.file("src/nativeInterop/cinterop/nieve.def")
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

@CacheableTask
abstract class GenerateNieveWebAssets : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val parser: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val query: RegularFileProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val encoded =
            Base64.getEncoder()
                .encodeToString(
                    GZIPInputStream(parser.get().asFile.inputStream()).use { it.readBytes() },
                )
        val escapedQuery = Base64.getEncoder().encodeToString(query.get().asFile.readBytes())
        val destination = outputDirectory.get().file("NieveWebAssets.kt").asFile
        destination.parentFile.mkdirs()
        destination.writeText(
            buildString {
                appendLine("package io.github.dxkbroom.lumis.nieve")
                appendLine("internal val parserBase64 = listOf(")
                encoded.chunked(8192).forEach { appendLine("    \"$it\", ") }
                appendLine(").joinToString(\"\")")
                appendLine("internal const val queryBase64 = \"$escapedQuery\"")
            },
        )
    }
}

val generateNieveWebAssets =
    tasks.register<GenerateNieveWebAssets>("generateNieveWebAssets") {
        parser.set(layout.projectDirectory.file("grammar/nieve.wasm.gz"))
        query.set(layout.projectDirectory.file("queries/highlights.scm"))
        outputDirectory.set(layout.buildDirectory.dir("generated/nieve-web"))
    }

kotlin.sourceSets {
    for (name in listOf("jsMain", "wasmJsMain")) {
        named(name) {
            kotlin.srcDir(
                files(generateNieveWebAssets.flatMap { it.outputDirectory })
                    .builtBy(generateNieveWebAssets),
            )
        }
    }
}
