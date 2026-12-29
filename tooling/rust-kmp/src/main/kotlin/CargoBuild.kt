package io.github.dxkbroom.rust.gradle

import java.io.File
import java.util.Locale
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.LocalState
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

/**
 * Builds exactly one Cargo artifact and stages it into a dedicated output directory. Cargo's
 * incremental cache is task-local state, never a published or shared task output.
 */
@DisableCachingByDefault(because = "Cargo builds depend on local rustup, linkers and system SDKs")
abstract class CargoBuild : DefaultTask() {
    @get:Inject protected abstract val execOperations: ExecOperations

    @get:Internal abstract val crateDirectory: DirectoryProperty

    // Cargo and rustc can embed absolute source paths, especially for debug builds.
    @get:Input
    val cratePath: String
        get() = crateDirectory.get().asFile.absolutePath

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val crateSources: ConfigurableFileCollection

    /** Path dependency source, external build scripts, headers, and SDK fingerprints. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val additionalInputs: ConfigurableFileCollection

    @get:Input abstract val cargoExecutable: Property<String>
    @get:Input abstract val toolchainFingerprint: Property<String>
    @get:Input abstract val libraryName: Property<String>
    @get:Input abstract val target: Property<RustTarget>
    @get:Input abstract val profile: Property<CargoProfile>
    @get:Input abstract val artifact: Property<RustArtifact>
    @get:Input abstract val features: SetProperty<String>
    @get:Input abstract val locked: Property<Boolean>
    @get:Input abstract val noDefaultFeatures: Property<Boolean>
    @get:Input abstract val environment: MapProperty<String, String>
    @get:Internal abstract val ndkDirectory: DirectoryProperty
    @get:Input abstract val androidMinSdk: Property<Int>
    @get:Input abstract val hostOs: Property<String>
    @get:Input abstract val hostArchitecture: Property<String>
    @get:Input abstract val outputRelativePath: Property<String>
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
    @get:LocalState abstract val cargoTargetDirectory: DirectoryProperty

    @get:Internal
    val artifactFile: Provider<RegularFile>
        get() = outputDirectory.file(outputRelativePath)

    /**
     * Track inherited settings that can influence Cargo/rustc and C toolchain builds without
     * capturing unrelated environment variables (which may contain credentials).
     */
    @get:Input
    val inheritedBuildEnvironment: Map<String, String>
        get() {
            val key = target.get().triple.replace('-', '_')
            val cargoKey = "CARGO_TARGET_${key.uppercase(Locale.ROOT)}"
            val names =
                setOf(
                    "PATH",
                    "CARGO_HOME",
                    "RUSTUP_HOME",
                    "RUSTUP_TOOLCHAIN",
                    "RUSTC",
                    "RUSTC_WRAPPER",
                    "RUSTC_WORKSPACE_WRAPPER",
                    "RUSTFLAGS",
                    "CARGO_ENCODED_RUSTFLAGS",
                    "CARGO_BUILD_RUSTFLAGS",
                    "CC",
                    "CXX",
                    "AR",
                    "CFLAGS",
                    "CXXFLAGS",
                    "CPPFLAGS",
                    "LDFLAGS",
                    "SDKROOT",
                    "MACOSX_DEPLOYMENT_TARGET",
                    "IPHONEOS_DEPLOYMENT_TARGET",
                    "CC_$key",
                    "CXX_$key",
                    "AR_$key",
                    "CFLAGS_$key",
                    "CXXFLAGS_$key",
                    "${cargoKey}_LINKER",
                    "${cargoKey}_RUSTFLAGS",
                )
            return System.getenv().filterKeys { it in names && it !in environment.get() }
        }

    @get:Input
    val ndkIdentity: String
        get() {
            if (target.get().androidAbi == null) return ""
            val directory = ndkDirectory.orNull?.asFile ?: return "<missing NDK>"
            val revision = directory.resolve("source.properties")
            return "${directory.absolutePath}\n${if (revision.isFile) revision.readText() else "<missing source.properties>"}"
        }

    init {
        cargoExecutable.convention("cargo")
        profile.convention(CargoProfile.Release)
        features.convention(emptySet())
        locked.convention(true)
        noDefaultFeatures.convention(false)
        environment.convention(emptyMap())
        androidMinSdk.convention(28)
        hostOs.convention(System.getProperty("os.name"))
        hostArchitecture.convention(System.getProperty("os.arch"))
        outputRelativePath.convention(
            target
                .zip(libraryName) { rustTarget, name -> rustTarget to name }
                .zip(artifact) { (rustTarget, name), kind ->
                    rustTarget.artifactFileName(name, kind)
                },
        )
    }

    @TaskAction
    fun build() {
        val rustTarget = target.get()
        val host = RustTarget.host(hostOs.get(), hostArchitecture.get())
        require(rustTarget.canBuildOn(host)) {
            "Rust target ${rustTarget.triple} cannot be built on ${host.triple} by this task. " +
                "Use its matching host or an Android NDK/Wasm cross target."
        }

        val crate = crateDirectory.get().asFile
        require(crate.resolve("Cargo.toml").isFile) { "Cargo.toml missing under $crate" }
        require(!locked.get() || crate.resolve("Cargo.lock").isFile) {
            "Cargo.lock missing under $crate; --locked requires a committed lockfile"
        }

        val cargoTarget = cargoTargetDirectory.get().asFile.canonicalFile
        val output = outputDirectory.get().asFile.canonicalFile
        val staged = output.resolve(outputRelativePath.get()).canonicalFile
        require(staged.toPath().startsWith(output.toPath()) && staged != output) {
            "Cargo output path must remain inside $output"
        }
        require(
            !output.toPath().startsWith(cargoTarget.toPath()) &&
                !cargoTarget.toPath().startsWith(output.toPath()),
        ) {
            "Cargo local state and staged output must be separate directories"
        }
        require(!crate.canonicalFile.toPath().startsWith(output.toPath())) {
            "Staged Cargo output must not contain the crate directory"
        }
        val kind = artifact.get()
        val sourceName = rustTarget.artifactFileName(libraryName.get(), kind)
        val localEnvironment = environment.get().toMutableMap()
        require("CARGO_TARGET_DIR" !in localEnvironment) {
            "Set cargoTargetDirectory rather than overriding CARGO_TARGET_DIR"
        }
        localEnvironment["CARGO_TARGET_DIR"] = cargoTarget.absolutePath
        rustTarget.androidAbi?.let { configureAndroid(it, host, localEnvironment) }

        val args =
            mutableListOf(
                cargoExecutable.get(),
                if (kind == RustArtifact.StaticLibrary) "rustc" else "build",
            )
        if (locked.get()) args += "--locked"
        if (profile.get() == CargoProfile.Release) args += "--release"
        args += listOf("--lib", "--target", rustTarget.triple)
        if (noDefaultFeatures.get()) args += "--no-default-features"
        val enabledFeatures = features.get().sorted()
        if (enabledFeatures.isNotEmpty())
            args += listOf("--features", enabledFeatures.joinToString(","))
        if (kind == RustArtifact.StaticLibrary) args += listOf("--crate-type", "staticlib")

        execOperations.exec {
            workingDir(crate)
            environment(localEnvironment)
            commandLine(args)
        }

        val artifactPath =
            cargoTarget.resolve("${rustTarget.triple}/${profile.get().directoryName}/$sourceName")
        require(artifactPath.isFile && artifactPath.length() > 0L) {
            "Cargo did not produce $artifactPath. Check Cargo.toml [lib] name and crate-type " +
                "(cdylib for shared and Wasm outputs)."
        }

        // Staging directories belong to one task only; remove obsolete artifact names.
        if (output.exists())
            check(output.deleteRecursively()) { "Cannot clean Cargo output $output" }
        check(staged.parentFile.mkdirs() || staged.parentFile.isDirectory) {
            "Cannot create Cargo staging directory ${staged.parentFile}"
        }
        artifactPath.copyTo(staged)
    }

    private fun configureAndroid(
        abi: AndroidAbi,
        host: RustTarget,
        env: MutableMap<String, String>,
    ) {
        val sdk = androidMinSdk.get()
        require(sdk >= abi.minimumApi) { "${abi.abiName} requires Android API ${abi.minimumApi}+" }
        val ndk =
            ndkDirectory.orNull?.asFile
                ?: error(
                    "Android NDK required for ${abi.abiName}; configure ndkDirectory or ANDROID_NDK_HOME",
                )
        val tag =
            when (host) {
                RustTarget.LinuxX64 -> "linux-x86_64"
                RustTarget.MacosX64,
                RustTarget.MacosArm64 -> "darwin-x86_64"
                RustTarget.WindowsX64 -> "windows-x86_64"
                else -> error("No verified Android NDK host prebuilt for ${host.triple}")
            }
        val bin = ndk.resolve("toolchains/llvm/prebuilt/$tag/bin")
        val windows = host == RustTarget.WindowsX64
        val clang = File(bin, "${abi.clangPrefix}$sdk-clang${if (windows) ".cmd" else ""}")
        val ar = File(bin, if (windows) "llvm-ar.exe" else "llvm-ar")
        require(clang.isFile && ar.isFile) {
            "Android NDK linker/archive tools missing: $clang and $ar. Check NDK and minSdk $sdk."
        }
        val key = abi.target.triple.replace('-', '_')
        val cargoKey = "CARGO_TARGET_${key.uppercase(Locale.ROOT)}"
        for ((name, value) in
            mapOf(
                "${cargoKey}_LINKER" to clang.absolutePath,
                "CC_$key" to clang.absolutePath,
                "AR_$key" to ar.absolutePath,
            )) {
            require(name !in env) { "Android toolchain manages $name; remove the override" }
            env[name] = value
        }
        val flags = "${cargoKey}_RUSTFLAGS"
        val globalFlags = setOf("RUSTFLAGS", "CARGO_ENCODED_RUSTFLAGS")
        require(globalFlags.none { it in env || !inheritedBuildEnvironment[it].isNullOrBlank() }) {
            "Use $flags for Android-specific Rust flags so page alignment is preserved"
        }
        env[flags] =
            listOfNotNull(
                    env[flags] ?: inheritedBuildEnvironment[flags],
                    "-Clink-arg=-Wl,-z,max-page-size=16384",
                )
                .joinToString(" ")
    }
}
