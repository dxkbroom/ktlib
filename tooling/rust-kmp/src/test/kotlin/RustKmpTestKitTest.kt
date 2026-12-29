package io.github.dxkbroom.rust.gradle

import de.infix.testBalloon.framework.core.testSuite
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome

/**
 * Real Gradle builds in isolated projects; Cargo is a deterministic test fixture, not mocked
 * Gradle.
 */
private class RustFixture : AutoCloseable {
    val root = createTempDirectory("rust-kmp-testkit-").toFile()
    val rust = root.resolve("rust")
    private val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
    val cargo = root.resolve(if (isWindows) "fake-cargo.cmd" else "fake-cargo")
    val calls = root.resolve("cargo-calls.log")
    val library = System.mapLibraryName("fixture")

    init {
        root.resolve("settings.gradle.kts").writeText("rootProject.name = \"rust-fixture\"\n")
        root
            .resolve("gradle.properties")
            .writeText(
                "org.gradle.jvmargs=-Xmx768m -Dfile.encoding=UTF-8\norg.gradle.parallel=false\n",
            )
        rust.resolve("src").mkdirs()
        rust
            .resolve("Cargo.toml")
            .writeText(
                "[package]\nname = \"fixture\"\nversion = \"0.1.0\"\nedition = \"2021\"\n",
            )
        rust.resolve("Cargo.lock").writeText("# fixture lock\n")
        rust.resolve("src/lib.rs").writeText("// deterministic Cargo fixture v1\n")
        if (isWindows) {
            cargo.writeText(
                """
                @echo off
                setlocal
                if "%1"=="--version" (echo fake cargo 1.0 & exit /b 0)
                echo %*>>"%~dp0cargo-calls.log"
                set "triple="
                :findTarget
                if "%1"=="" goto buildOutput
                if "%1"=="--target" (set "triple=%2" & goto buildOutput)
                shift
                goto findTarget
                :buildOutput
                set "output=%CARGO_TARGET_DIR%\%triple%\release"
                if not exist "%output%" mkdir "%output%"
                if "%triple%"=="wasm32-unknown-unknown" (echo fixture wasm>"%output%\fixture.wasm" & exit /b 0)
                type src\lib.rs > "%output%\$library"
                """
                    .trimIndent() + "\r\n",
            )
        } else {
            cargo.writeText(
                """
                #!/bin/sh
                set -eu
                if [ "${'$'}1" = '--version' ]; then printf 'fake cargo 1.0\n'; exit; fi
                printf '%s\n' "${'$'}*" >> ../cargo-calls.log
                triple=''
                while [ "${'$'}#" -gt 0 ]; do
                  if [ "${'$'}1" = '--target' ]; then shift; triple="${'$'}1"; fi
                  shift
                done
                output="${'$'}CARGO_TARGET_DIR${'$'}{triple:+/${'$'}triple}/release"
                mkdir -p "${'$'}output"
                if [ "${'$'}triple" = 'wasm32-unknown-unknown' ]; then
                  printf '\000asm\001\000\000\000' > "${'$'}output/fixture.wasm"
                else
                  cat src/lib.rs > "${'$'}output/$library"
                fi
                """
                    .trimIndent() + "\n",
            )
            assertTrue(cargo.setExecutable(true), "could not mark fake Cargo executable")
        }
    }

    fun buildScript(
        dsl: String,
        extra: String = "",
        targets: String = "jvm(\"desktop\")",
        fingerprint: Boolean = true,
    ) {
        val fingerprintDsl =
            if (fingerprint) "toolchainFingerprint.set(\"test-fixture-toolchain-v1\")" else ""
        root
            .resolve("build.gradle.kts")
            .writeText(
                """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("io.github.dxkbroom.rust-kmp")
            }
            kotlin { $targets }
            rust {
                crateDirectory.set(layout.projectDirectory.dir("rust"))
                cargoExecutable.set(layout.projectDirectory.file("${cargo.name}").asFile.absolutePath)
                libraryName.set("fixture")
                $fingerprintDsl
                $dsl
            }
            $extra
            """
                    .trimIndent(),
            )
    }

    fun run(vararg tasks: String, failure: Boolean = false): BuildResult {
        val runner =
            GradleRunner.create()
                .withProjectDir(root)
                .withPluginClasspath()
                .withArguments(
                    tasks.toList() +
                        listOf("--offline", "--no-build-cache", "--max-workers=1", "--stacktrace"),
                )
        // Reuse the caller's warmed Gradle cache instead of duplicating KGP/AGP distributions.
        System.getenv("GRADLE_USER_HOME")?.let { runner.withTestKitDir(File(it)) }
        return if (failure) runner.buildAndFail() else runner.build()
    }

    fun expectTask(result: BuildResult, path: String, outcome: TaskOutcome) {
        assertEquals(
            outcome,
            assertNotNull(result.task(path), result.output).outcome,
            result.output,
        )
    }

    fun callCount(): Int = if (calls.isFile) calls.readLines().size else 0

    override fun close() {
        root.deleteRecursively()
    }
}

val RustKmpTestKitTest by testSuite {
    test("help configures the plugin without invoking Cargo or creating artifacts") {
        RustFixture().use { fixture ->
            fixture.buildScript("jvm { features.add(\"jni\") }", fingerprint = false)
            // If configuration eagerly tries Cargo, even `help` cannot succeed.
            assertTrue(fixture.cargo.delete())
            val result = fixture.run("help")
            fixture.expectTask(result, ":help", TaskOutcome.SUCCESS)
            assertFalse(fixture.calls.exists())
            assertFalse(fixture.root.resolve("build/cargo").exists())
            assertEquals(null, result.task(":cargoBuildJvm"))
        }
    }

    test(
        "a custom JVM target consumes generated resources and artifacts lazily and incrementally",
    ) {
        RustFixture().use { fixture ->
            fixture.buildScript(
                "jvm { features.add(\"jni\") }",
                """
                tasks.register<Sync>("probeArtifact") {
                    from(rust.artifacts.jvmLibrary)
                    into(layout.buildDirectory.dir("probe"))
                }
                """
                    .trimIndent(),
            )
            val initial = fixture.run("probeArtifact", "desktopProcessResources")
            fixture.expectTask(initial, ":cargoBuildJvm", TaskOutcome.SUCCESS)
            assertEquals(1, fixture.callCount())
            assertContains(fixture.calls.readText(), "jni")
            assertEquals(null, initial.task(":cargoBuildWeb"))
            val artifact = fixture.root.resolve("build/probe/${fixture.library}")
            assertEquals(fixture.rust.resolve("src/lib.rs").readText(), artifact.readText())
            val resource =
                fixture.root
                    .resolve("build/processedResources/desktop/main")
                    .walkTopDown()
                    .firstOrNull { it.isFile && it.name == fixture.library }
            assertNotNull(resource, "native resource not attached to custom JVM target")
            assertEquals(artifact.readText(), resource.readText())

            val unchanged = fixture.run("probeArtifact", "desktopProcessResources")
            fixture.expectTask(unchanged, ":cargoBuildJvm", TaskOutcome.UP_TO_DATE)
            assertEquals(1, fixture.callCount())

            fixture.rust.resolve("src/lib.rs").appendText("// changed source v2\n")
            val changed = fixture.run("probeArtifact", "desktopProcessResources")
            fixture.expectTask(changed, ":cargoBuildJvm", TaskOutcome.SUCCESS)
            assertEquals(2, fixture.callCount())
            assertContains(artifact.readText(), "changed source v2")
        }
    }

    test("a generated JVM artifact supports configuration cache reuse") {
        RustFixture().use { fixture ->
            fixture.buildScript(
                "jvm {}",
                """
                tasks.register<Sync>("probeCachedArtifact") {
                    from(rust.artifacts.jvmLibrary)
                    into(layout.buildDirectory.dir("probe-cache"))
                }
                """
                    .trimIndent(),
            )
            val args =
                arrayOf(
                    "probeCachedArtifact",
                    "--configuration-cache",
                    "--configuration-cache-problems=fail",
                )
            val initial = fixture.run(*args)
            fixture.expectTask(initial, ":cargoBuildJvm", TaskOutcome.SUCCESS)
            assertContains(initial.output, "Configuration cache entry stored")
            assertEquals(1, fixture.callCount())
            val cached = fixture.run(*args)
            assertContains(cached.output, "Reusing configuration cache")
            fixture.expectTask(cached, ":cargoBuildJvm", TaskOutcome.UP_TO_DATE)
            assertEquals(1, fixture.callCount())
            assertEquals(
                fixture.rust.resolve("src/lib.rs").readText(),
                fixture.root.resolve("build/probe-cache/${fixture.library}").readText(),
            )
        }
    }

    test("duplicate typed lane configuration fails before executing Cargo") {
        RustFixture().use { fixture ->
            fixture.buildScript("jvm {}; jvm {}")
            val result = fixture.run("help", failure = true)
            assertContains(result.output, "Configure rust.jvm only once")
            assertFalse(fixture.calls.exists())
        }
    }

    test("invalid Cargo library identifiers fail before executing Cargo") {
        RustFixture().use { fixture ->
            fixture.buildScript("libraryName.set(\"../invalid\"); jvm {}")
            val result = fixture.run("cargoBuildJvm", failure = true)
            assertContains(result.output, "Rust library name must be a Cargo library identifier")
            assertFalse(fixture.calls.exists())
        }
    }

    test("the web artifact provider runs only its Cargo producer") {
        RustFixture().use { fixture ->
            fixture.buildScript(
                "web {}",
                """
                tasks.register<Sync>("probeWeb") {
                    from(rust.artifacts.webWasm)
                    into(layout.buildDirectory.dir("probe-web"))
                }
                """
                    .trimIndent(),
                targets = "jvm(\"desktop\"); wasmJs { browser() }",
            )
            val result = fixture.run("probeWeb")
            fixture.expectTask(result, ":cargoBuildWeb", TaskOutcome.SUCCESS)
            assertEquals(null, result.task(":cargoBuildJvm"))
            assertEquals(1, fixture.callCount())
            assertContains(fixture.calls.readText(), "wasm32-unknown-unknown")
            assertTrue(fixture.root.resolve("build/probe-web/fixture.wasm").isFile)
        }
    }
}
