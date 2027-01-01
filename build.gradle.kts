import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.CommandLineArgumentProvider

plugins {
    base
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    id("org.jetbrains.compose.hot-reload") version "1.3.0" apply false
    alias(libs.plugins.android.kmp) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.testballoon) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.spotless)
}

allprojects {
    group = "io.github.dxkbroom"
    version = "0.1.0-SNAPSHOT"

    // Use mise-managed Node.js instead of downloading a Gradle-local distribution.
    val nodeProject = this
    // Resolve wasm-opt through the settings repository for production Wasm builds.
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin> {
        nodeProject
            .the<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec>()
            .downloadBaseUrl
            .unset()
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin> {
        nodeProject.the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().download =
            false
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
        nodeProject
            .the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>()
            .download = false
    }
}

spotless {
    kotlin {
        target("modules/**/*.kt", "examples/**/*.kt", "tooling/**/*.kt", "smoke-consumer/**/*.kt")
        targetExclude("**/build/**", "**/.gradle/**")
        ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build/**", "**/.gradle/**")
        ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
    }
}

val publishedModules =
    listOf(
        ":modules:uikit",
        ":modules:lumis",
        ":modules:lumis-nieve",
        ":modules:code-compose",
        ":modules:code-explorer",
        ":modules:diff-review",
        ":modules:satteri-code",
        ":modules:satteri",
        ":modules:satteri-compose",
        ":tooling:detekt-testballoon",
    )

tasks.register("publishSmoke") {
    group = "publishing"
    description = "Publish only to the local build/maven-repo directory."
    dependsOn(publishedModules.map { "$it:publishAllPublicationsToSmokeRepository" })
}

subprojects {
    if (
        path.startsWith(":modules:") ||
            path.startsWith(":examples:") ||
            path == ":tooling:lint-rules" ||
            path == ":tooling:detekt-testballoon"
    ) {
        pluginManager.apply("dev.detekt")
        val kotlinSources = fileTree("src") { include("**/*.kt") }
        extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
            source.setFrom(kotlinSources)
            config.setFrom(rootProject.file("config/detekt/detekt.yml"))
            buildUponDefaultConfig = false
        }
        tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
            exclude { element -> element.file.invariantSeparatorsPath.contains("/build/") }
            // Detekt 2.0 alpha flattens expect/actual into one analysis module.
            // Compile and syntax-lint every clipboard adapter; typed lint resolves the
            // compiled declaration and analyzes the rest of UIKit without false errors.
            if (
                project.path in setOf(":modules:lumis", ":modules:lumis-nieve") && name != "detekt"
            ) {
                exclude { element ->
                    element.file.name == "Bridge.kt" || element.file.name.startsWith("Bridge.")
                }
            }
            if (project.path == ":examples:code-playground" && name != "detekt") {
                exclude { element ->
                    element.file.name == "ExplorerHttpClient.kt" ||
                        element.file.name == "LocalRepository.kt"
                }
            }
            if (project.path == ":modules:uikit" && name != "detekt") {
                exclude { element -> element.file.name.startsWith("PlainTextClipboard") }
            }
        }
        // The rules module analyzes its own source against the main-rule JAR only.
        // runtimeElements is built by jar/compileKotlin, never the rule module's check/test tasks.
        dependencies.add(
            "detektPlugins",
            dependencies.project(
                mapOf("path" to ":tooling:lint-rules", "configuration" to "runtimeElements"),
            ),
        )
    }
}

/** Current-host JNI argument for Android JVM tests. */
abstract class AndroidHostJniArgument : CommandLineArgumentProvider {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val library: ConfigurableFileCollection

    override fun asArguments(): List<String> =
        listOf("-Djava.library.path=${library.singleFile.parentFile.absolutePath}")
}

subprojects {
    if (path in setOf(":modules:satteri-compose", ":examples:satteri-playground")) {
        val hostJniDependencies = configurations.dependencyScope("satteriHostJniDependencies")
        val hostJni =
            configurations.resolvable("satteriHostJni") {
                extendsFrom(hostJniDependencies.get())
                isTransitive = false
            }
        dependencies.add(
            hostJniDependencies.name,
            dependencies.project(
                mapOf("path" to ":modules:satteri", "configuration" to "androidHostJni"),
            ),
        )
        tasks.withType<Test>().configureEach {
            if (name == "testAndroidHostTest") {
                val argument = objects.newInstance<AndroidHostJniArgument>()
                argument.library.from(hostJni)
                dependsOn(hostJni)
                jvmArgumentProviders.add(argument)
            }
        }
    }
}

// Plain source analysis and compilation-aware analysis are intentionally separate.
// The latter is the only task advertised as semantic lint.
tasks.register("syntaxLint") {
    group = "verification"
    description = "Run Detekt's syntax-only lint on library, example and lint tooling modules."
    dependsOn(
        ":modules:uikit:detekt",
        ":modules:lumis:detekt",
        ":modules:lumis-nieve:detekt",
        ":modules:code-compose:detekt",
        ":modules:code-explorer:detekt",
        ":modules:diff-review:detekt",
        ":modules:satteri-code:detekt",
        ":examples:code-playground:detekt",
        ":examples:code-playground:androidApp:detekt",
        ":examples:uikit-gallery:detekt",
        ":examples:uikit-gallery:androidApp:detekt",
        ":modules:satteri:detekt",
        ":modules:satteri-compose:detekt",
        ":examples:satteri-playground:detekt",
        ":examples:satteri-playground:androidApp:detekt",
        ":tooling:lint-rules:detekt",
        ":tooling:detekt-testballoon:detekt",
    )
}

val semanticLint =
    tasks.register("semanticLint") {
        group = "verification"
        description =
            "Run type-resolved Detekt on main and test JVM, KMP JVM and Android debug compilations; verify custom lint fixture."
        dependsOn(
            ":modules:diff-review:detektMainJvm",
            ":modules:diff-review:detektTestJvm",
            ":modules:diff-review:detektMainAndroid",
            ":modules:diff-review:detektHostTestAndroid",
            ":modules:code-explorer:detektMainJvm",
            ":modules:code-explorer:detektTestJvm",
            ":modules:code-explorer:detektMainAndroid",
            ":modules:code-explorer:detektHostTestAndroid",
            ":modules:code-compose:detektMainJvm",
            ":modules:code-compose:detektTestJvm",
            ":modules:code-compose:detektMainAndroid",
            ":modules:code-compose:detektHostTestAndroid",
            ":modules:satteri-code:detektMainJvm",
            ":modules:satteri-code:detektTestJvm",
            ":modules:satteri-code:detektMainAndroid",
            ":modules:satteri-code:detektHostTestAndroid",
            ":examples:code-playground:detektMainDesktop",
            ":examples:code-playground:detektTestDesktop",
            ":examples:code-playground:detektMainAndroid",
            ":examples:code-playground:detektHostTestAndroid",
            ":examples:code-playground:androidApp:detektDebug",
            ":modules:lumis-nieve:detektMainJvm",
            ":modules:lumis-nieve:detektTestJvm",
            ":modules:lumis-nieve:detektMainAndroid",
            ":modules:lumis-nieve:detektHostTestAndroid",
            ":modules:lumis:detektMainJvm",
            ":modules:lumis:detektTestJvm",
            ":modules:lumis:detektMainAndroid",
            ":modules:lumis:detektHostTestAndroid",
            ":modules:uikit:detektMainJvm",
            ":modules:uikit:detektTestJvm",
            ":modules:uikit:detektMainAndroid",
            ":modules:uikit:detektHostTestAndroid",
            ":examples:uikit-gallery:detektMainDesktop",
            ":examples:uikit-gallery:detektTestDesktop",
            ":examples:uikit-gallery:detektMainAndroid",
            ":examples:uikit-gallery:detektHostTestAndroid",
            ":examples:uikit-gallery:androidApp:detektDebug",
            ":modules:satteri:detektMainJvm",
            ":modules:satteri:detektTestJvm",
            ":modules:satteri:detektMainAndroid",
            ":modules:satteri:detektHostTestAndroid",
            ":modules:satteri-compose:detektMainJvm",
            ":modules:satteri-compose:detektMainAndroid",
            ":modules:satteri-compose:detektTestJvm",
            ":modules:satteri-compose:detektHostTestAndroid",
            ":examples:satteri-playground:detektMainDesktop",
            ":examples:satteri-playground:detektTestDesktop",
            ":examples:satteri-playground:detektMainAndroid",
            ":examples:satteri-playground:detektHostTestAndroid",
            ":examples:satteri-playground:androidApp:detektDebug",
            ":tooling:lint-rules:detektMain",
            ":tooling:lint-rules:detektTest",
            ":tooling:detekt-testballoon:detektMain",
            ":tooling:detekt-testballoon:detektTest",
            ":tooling:lint-fixtures:verifySemanticLint",
        )
    }

tasks.named("check") {
    dependsOn("syntaxLint", semanticLint, gradle.includedBuild("rust-kmp").task(":check"))
}
