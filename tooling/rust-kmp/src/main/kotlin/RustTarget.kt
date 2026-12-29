package io.github.dxkbroom.rust.gradle

/** Cargo's standard profiles; Debug uses Cargo's dev profile. */
enum class CargoProfile(val directoryName: String) {
    Release("release"),
    Debug("debug"),
}

enum class RustArtifact {
    SharedLibrary,
    StaticLibrary,
    Wasm,
}

/** Rust triples, not Kotlin or Android target names. */
enum class RustTarget(val triple: String) {
    LinuxX64("x86_64-unknown-linux-gnu"),
    LinuxArm64("aarch64-unknown-linux-gnu"),
    MacosX64("x86_64-apple-darwin"),
    MacosArm64("aarch64-apple-darwin"),
    WindowsX64("x86_64-pc-windows-msvc"),
    WindowsArm64("aarch64-pc-windows-msvc"),
    AndroidArm64("aarch64-linux-android"),
    AndroidX64("x86_64-linux-android"),
    AndroidArm32("armv7-linux-androideabi"),
    AndroidX86("i686-linux-android"),
    IosArm64("aarch64-apple-ios"),
    IosSimulatorArm64("aarch64-apple-ios-sim"),
    IosX64("x86_64-apple-ios"),
    Wasm32UnknownUnknown("wasm32-unknown-unknown");

    val androidAbi: AndroidAbi?
        get() = AndroidAbi.entries.firstOrNull { it.target == this }

    fun artifactFileName(libraryName: String, artifact: RustArtifact): String {
        require(libraryName.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
            "Rust library name must be a Cargo library identifier: $libraryName"
        }
        val windows = this == WindowsX64 || this == WindowsArm64
        return when (artifact) {
            RustArtifact.Wasm -> {
                require(this == Wasm32UnknownUnknown) {
                    "Wasm artifacts require a Wasm Rust target"
                }
                "$libraryName.wasm"
            }
            RustArtifact.SharedLibrary -> {
                require(this != Wasm32UnknownUnknown) { "Use RustArtifact.Wasm for Wasm targets" }
                when {
                    windows -> "$libraryName.dll"
                    this == MacosX64 || this == MacosArm64 || triple.contains("apple-ios") ->
                        "lib$libraryName.dylib"
                    else -> "lib$libraryName.so"
                }
            }
            RustArtifact.StaticLibrary -> {
                require(this != Wasm32UnknownUnknown) {
                    "Wasm is not a native static library target"
                }
                if (windows) "$libraryName.lib" else "lib$libraryName.a"
            }
        }
    }

    /** A native compiler/linker is required for desktop targets; Android uses its own NDK. */
    fun canBuildOn(host: RustTarget): Boolean =
        when {
            this == Wasm32UnknownUnknown -> true
            androidAbi != null -> host in desktopTargets
            triple.contains("apple-ios") -> host == MacosArm64 || host == MacosX64
            else -> this == host
        }

    companion object {
        private val desktopTargets =
            setOf(LinuxX64, LinuxArm64, MacosX64, MacosArm64, WindowsX64, WindowsArm64)

        fun host(
            osName: String = System.getProperty("os.name"),
            architecture: String = System.getProperty("os.arch"),
        ): RustTarget {
            val os = osName.lowercase()
            val arm64 = architecture.lowercase() in setOf("aarch64", "arm64")
            require(arm64 || architecture.lowercase() in setOf("amd64", "x86_64")) {
                "Unsupported Rust host architecture: $architecture"
            }
            return when {
                os.contains("linux") -> if (arm64) LinuxArm64 else LinuxX64
                os.contains("mac") || os.contains("darwin") -> if (arm64) MacosArm64 else MacosX64
                os.contains("windows") -> if (arm64) WindowsArm64 else WindowsX64
                else -> error("Unsupported Rust host operating system: $osName")
            }
        }
    }
}

enum class AndroidAbi(
    val target: RustTarget,
    val abiName: String,
    internal val clangPrefix: String,
    internal val minimumApi: Int,
) {
    Arm64V8a(RustTarget.AndroidArm64, "arm64-v8a", "aarch64-linux-android", 21),
    X86_64(RustTarget.AndroidX64, "x86_64", "x86_64-linux-android", 21),
    ArmeabiV7a(RustTarget.AndroidArm32, "armeabi-v7a", "armv7a-linux-androideabi", 16),
    X86(RustTarget.AndroidX86, "x86", "i686-linux-android", 16),
}
