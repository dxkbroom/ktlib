package io.github.dxkbroom.rust.gradle

import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import java.io.File
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

class RustKmpPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.extensions.create("rust", RustKmpExtension::class.java, project)
    }
}

abstract class CargoLane {
    abstract val features: SetProperty<String>
    abstract val noDefaultFeatures: Property<Boolean>
    abstract val environment: MapProperty<String, String>
}

abstract class JvmRustLane : CargoLane() {
    abstract val target: Property<RustTarget>
    abstract val resourcePrefix: Property<String>
}

abstract class AndroidRustLane : CargoLane() {
    abstract val abis: SetProperty<AndroidAbi>
    abstract val minSdk: Property<Int>
    abstract val ndkDirectory: DirectoryProperty
    abstract val hostTestJni: Property<Boolean>
}

abstract class NativeRustLane : CargoLane() {
    abstract val cinteropName: Property<String>
    abstract val definitionFile: RegularFileProperty
    abstract val includeDirectories: ConfigurableFileCollection
    abstract val bindingsSource: ConfigurableFileCollection
    /** Override a Kotlin target name's default native Rust triple. */
    abstract val targetOverrides: MapProperty<String, RustTarget>
}

abstract class WebRustLane : CargoLane() {
    abstract val target: Property<RustTarget>
}

class RustArtifacts internal constructor(objects: ObjectFactory) {
    internal val jvm = objects.fileProperty()
    internal val web = objects.fileProperty()
    val jvmLibrary: Provider<RegularFile>
        get() = jvm

    val webWasm: Provider<RegularFile>
        get() = web
}

abstract class RustKmpExtension @Inject constructor(private val project: Project) {
    abstract val crateDirectory: DirectoryProperty
    abstract val libraryName: Property<String>
    abstract val cargoExecutable: Property<String>
    abstract val profile: Property<CargoProfile>
    abstract val locked: Property<Boolean>
    abstract val features: SetProperty<String>
    abstract val noDefaultFeatures: Property<Boolean>
    abstract val environment: MapProperty<String, String>
    abstract val additionalInputs: ConfigurableFileCollection
    abstract val toolchainFingerprint: Property<String>

    val artifacts: RustArtifacts = RustArtifacts(project.objects)
    private var jvmTask: TaskProvider<CargoBuild>? = null
    private var androidConfigured = false
    private var nativeConfigured = false
    private var webConfigured = false

    init {
        crateDirectory.convention(project.layout.projectDirectory.dir("rust"))
        cargoExecutable.convention(project.providers.environmentVariable("CARGO").orElse("cargo"))
        profile.convention(CargoProfile.Release)
        locked.convention(true)
        features.convention(emptySet())
        noDefaultFeatures.convention(false)
        environment.convention(emptyMap())
        toolchainFingerprint.convention(
            project.providers.of(CargoToolchainFingerprint::class.java) {
                parameters.cargoExecutable.set(cargoExecutable)
                parameters.rustcExecutable.set(
                    project.providers.environmentVariable("RUSTC").orElse("rustc"),
                )
                parameters.crateDirectory.set(crateDirectory)
                parameters.environment.set(environment)
            },
        )
    }

    private fun <T : CargoLane> lane(type: Class<T>, action: Action<T>): T =
        project.objects.newInstance(type).also {
            it.features.convention(emptySet())
            it.noDefaultFeatures.convention(noDefaultFeatures)
            it.environment.convention(emptyMap())
            action.execute(it)
        }

    fun jvm(action: Action<JvmRustLane>) {
        check(jvmTask == null) { "Configure rust.jvm only once" }
        requireKmp().also { kmp ->
            require(kmp.targets.any { it.platformType == KotlinPlatformType.jvm }) {
                "Declare a Kotlin JVM target before configuring rust.jvm"
            }
        }
        val lane =
            lane(
                JvmRustLane::class.java,
                Action {
                    target.convention(RustTarget.host())
                    resourcePrefix.convention("native")
                    action.execute(this)
                },
            )
        val relativePath =
            lane.target
                .zip(libraryName) { target, name ->
                    val os =
                        when (target) {
                            RustTarget.LinuxX64,
                            RustTarget.LinuxArm64 -> "linux"
                            RustTarget.MacosX64,
                            RustTarget.MacosArm64 -> "macos"
                            RustTarget.WindowsX64,
                            RustTarget.WindowsArm64 -> "windows"
                            else ->
                                error("Rust JVM target must be Linux, macOS or Windows: $target")
                        }
                    val arch =
                        when (target) {
                            RustTarget.LinuxX64,
                            RustTarget.MacosX64,
                            RustTarget.WindowsX64 -> "x86_64"
                            else -> "aarch64"
                        }
                    "$os-$arch/${target.artifactFileName(name, RustArtifact.SharedLibrary)}"
                }
                .zip(lane.resourcePrefix) { path, prefix -> "${prefix.trim('/')}/$path" }
        val outputDirectory = project.layout.buildDirectory.dir("generated/rust-kmp/cargoBuildJvm")
        val task =
            cargo(
                "cargoBuildJvm",
                lane,
                lane.target,
                RustArtifact.SharedLibrary,
                relativePath,
                outputDirectory,
            )

        jvmTask = task
        artifacts.jvm.set(task.flatMap { it.artifactFile })
        withKmp { kmp ->
            kmp.targets.configureEach {
                if (platformType == KotlinPlatformType.jvm) {
                    compilations
                        .getByName("main")
                        .defaultSourceSet
                        .resources
                        // Keep the directory static for IDE model builders; attach the producer
                        // explicitly instead of exposing a task-output provider as a source root.
                        .srcDir(project.files(outputDirectory).builtBy(task))
                }
            }
        }
    }

    fun android(action: Action<AndroidRustLane>) {
        check(!androidConfigured) { "Configure rust.android only once" }
        androidConfigured = true
        requireKmp()
        require(project.pluginManager.hasPlugin("com.android.kotlin.multiplatform.library")) {
            "Apply the Kotlin Multiplatform Android library plugin before rust.android"
        }
        val lane =
            lane(
                AndroidRustLane::class.java,
                Action {
                    abis.convention(setOf(AndroidAbi.Arm64V8a))
                    minSdk.convention(28)
                    hostTestJni.convention(false)
                    val home =
                        project.providers
                            .environmentVariable("ANDROID_NDK_HOME")
                            .orElse(project.providers.environmentVariable("ANDROID_NDK_ROOT"))
                    // Capture only serializable file-system values, never `project` or this
                    // extension, whose task fields would make the provider configuration-cache
                    // incompatible.
                    val projectDirectory = project.layout.projectDirectory
                    ndkDirectory.convention(
                        project.layout.dir(
                            home.map { path ->
                                val file = File(path)
                                if (file.isAbsolute) file else projectDirectory.file(path).asFile
                            },
                        ),
                    )
                    action.execute(this)
                },
            )
        require(lane.abis.get().isNotEmpty()) { "rust.android requires at least one ABI" }
        val tasks =
            lane.abis.get().map { abi ->
                cargo(
                        "cargoBuildAndroid${abi.name.titlecaseFirst()}",
                        lane,
                        project.provider { abi.target },
                        RustArtifact.SharedLibrary,
                        relativePath =
                            libraryName.map {
                                "${abi.abiName}/${abi.target.artifactFileName(it, RustArtifact.SharedLibrary)}"
                            },
                    )
                    .also { task ->
                        task.configure {
                            ndkDirectory.set(lane.ndkDirectory)
                            androidMinSdk.set(lane.minSdk)
                        }
                    }
            }
        project.pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
            val components =
                project.extensions.getByType(
                    KotlinMultiplatformAndroidComponentsExtension::class.java,
                )
            components.onVariants { variant ->
                val sources =
                    requireNotNull(variant.sources.jniLibs) {
                        "Android KMP variant has no JNI source API"
                    }
                tasks.forEach { task ->
                    sources.addGeneratedSourceDirectory(task, CargoBuild::outputDirectory)
                }
            }
        }
        if (lane.hostTestJni.get()) {
            val host =
                requireNotNull(jvmTask) { "rust.jvm must be configured before android.hostTestJni" }
            project.tasks.withType(Test::class.java).configureEach {
                if (name.contains("android", ignoreCase = true)) {
                    dependsOn(host)
                    val libraryPath = host.flatMap { it.artifactFile }.map { it.asFile.parent }
                    jvmArgumentProviders.add(NativeLibraryPath(libraryPath))
                }
            }
        }
    }

    fun native(action: Action<NativeRustLane>) {
        check(!nativeConfigured) { "Configure rust.native only once" }
        nativeConfigured = true
        require(requireKmp().targets.withType(KotlinNativeTarget::class.java).isNotEmpty()) {
            "Declare Kotlin/Native targets before configuring rust.native"
        }
        val lane =
            lane(
                NativeRustLane::class.java,
                Action {
                    targetOverrides.convention(emptyMap())
                    action.execute(this)
                },
            )
        withKmp { kmp ->
            val host = RustTarget.host()
            kmp.targets.withType(KotlinNativeTarget::class.java).configureEach {
                val kotlinTarget = name
                val rustTarget =
                    lane.targetOverrides.get()[kotlinTarget] ?: defaultRustTarget(konanTarget.name)
                // Kotlin/Native leaves unsupported targets out of normal builds, but IDE sync
                // still follows cinterop wiring. Do not attach Rust tasks to targets this host
                // cannot build (for example iOS on Linux).
                if (!rustTarget.canBuildOn(host)) return@configureEach
                val capitalized = kotlinTarget.titlecaseFirst()
                val cargoTask =
                    cargo(
                        "cargoBuildNative$capitalized",
                        lane,
                        project.provider { rustTarget },
                        RustArtifact.StaticLibrary,
                        relativePath =
                            libraryName.map {
                                rustTarget.artifactFileName(it, RustArtifact.StaticLibrary)
                            },
                    )
                val definition =
                    project.tasks.register(
                        "generateRustDef$capitalized",
                        GenerateRustDef::class.java,
                    ) {
                        template.set(lane.definitionFile)
                        archive.set(cargoTask.flatMap { it.artifactFile })
                        outputFile.set(
                            project.layout.buildDirectory.file(
                                "generated/rust-kmp/cinterop/$kotlinTarget/${lane.cinteropName.get()}.def",
                            ),
                        )
                    }
                compilations.getByName("main").apply {
                    defaultSourceSet.kotlin.srcDirs(lane.bindingsSource)
                    val interop =
                        cinterops.create(lane.cinteropName.get()) {
                            definitionFile.set(definition.flatMap { it.outputFile })
                            includeDirs.allHeaders(lane.includeDirectories)
                        }
                    project.tasks
                        .matching { it.name == interop.interopProcessingTaskName }
                        .configureEach {
                            dependsOn(definition)
                            inputs.file(cargoTask.flatMap { it.artifactFile })
                            inputs.files(lane.includeDirectories)
                        }
                }
            }
        }
    }

    fun web(action: Action<WebRustLane>) {
        check(!webConfigured) { "Configure rust.web only once" }
        webConfigured = true
        requireKmp()
        val lane =
            lane(
                WebRustLane::class.java,
                Action {
                    target.convention(RustTarget.Wasm32UnknownUnknown)
                    action.execute(this)
                },
            )
        val relativePath =
            lane.target.zip(libraryName) { target, name ->
                target.artifactFileName(name, RustArtifact.Wasm)
            }
        val task = cargo("cargoBuildWeb", lane, lane.target, RustArtifact.Wasm, relativePath)
        artifacts.web.set(task.flatMap { it.artifactFile })
    }

    private fun requireKmp(): KotlinMultiplatformExtension {
        require(project.pluginManager.hasPlugin("org.jetbrains.kotlin.multiplatform")) {
            "Apply org.jetbrains.kotlin.multiplatform before configuring rust"
        }
        return project.extensions.getByType(KotlinMultiplatformExtension::class.java)
    }

    private fun withKmp(configure: (KotlinMultiplatformExtension) -> Unit) {
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            configure(project.extensions.getByType(KotlinMultiplatformExtension::class.java))
        }
    }

    private fun cargo(
        name: String,
        lane: CargoLane,
        target: Provider<RustTarget>,
        kind: RustArtifact,
        relativePath: Provider<String>,
        outputDirectory: Provider<Directory> =
            project.layout.buildDirectory.dir("generated/rust-kmp/$name"),
    ): TaskProvider<CargoBuild> =
        project.tasks.register(name, CargoBuild::class.java) {
            group = "rust"
            description = "Build Rust artifact for $name"
            crateDirectory.set(this@RustKmpExtension.crateDirectory)
            crateSources.from(
                this@RustKmpExtension.crateDirectory.map { directory ->
                    directory.asFileTree.matching {
                        exclude("**/target/**", "**/.git/**", "**/build/**")
                    }
                },
            )
            additionalInputs.from(this@RustKmpExtension.additionalInputs)
            cargoExecutable.set(this@RustKmpExtension.cargoExecutable)
            toolchainFingerprint.set(this@RustKmpExtension.toolchainFingerprint)
            libraryName.set(this@RustKmpExtension.libraryName)
            this.target.set(target)
            profile.set(this@RustKmpExtension.profile)
            artifact.set(kind)
            features.set(
                this@RustKmpExtension.features.zip(lane.features) { common, local ->
                    common + local
                },
            )
            locked.set(this@RustKmpExtension.locked)
            noDefaultFeatures.set(lane.noDefaultFeatures)
            environment.set(
                this@RustKmpExtension.environment.zip(lane.environment) { common, local ->
                    common + local
                },
            )
            this.outputDirectory.set(outputDirectory)
            outputRelativePath.set(relativePath)
            cargoTargetDirectory.set(project.layout.buildDirectory.dir("cargo/$name"))
        }
}

private fun String.titlecaseFirst(): String = replaceFirstChar { it.uppercase() }

private fun defaultRustTarget(konanName: String): RustTarget =
    when (konanName.lowercase()) {
        "linux_x64",
        "linuxx64" -> RustTarget.LinuxX64
        "linux_arm64",
        "linuxarm64" -> RustTarget.LinuxArm64
        "macos_x64",
        "macosx64" -> RustTarget.MacosX64
        "macos_arm64",
        "macosarm64" -> RustTarget.MacosArm64
        "ios_arm64",
        "iosarm64" -> RustTarget.IosArm64
        "ios_simulator_arm64",
        "iossimulatorarm64" -> RustTarget.IosSimulatorArm64
        "ios_x64",
        "iosx64" -> RustTarget.IosX64
        else ->
            error(
                "No default Rust triple for Kotlin/Native target $konanName; set rust.native.targetOverrides",
            )
    }
