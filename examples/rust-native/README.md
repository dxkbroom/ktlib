# Independent Rust/Kotlin fixture

A dependency-free Rust crate exports one checked arithmetic function, `checked_square(i32) -> i32`. Rust computes the square and uses a negative sentinel only on overflow; common Kotlin maps that sentinel to null. This deliberately uses a different crate, package, C ABI and bridge from Satteri.

The Gradle plugin builds and packages the artifact for JVM, Android arm64, Linux x64, JS and Kotlin/Wasm. JVM and Android have primitive-only JNI, Kotlin/Native uses C interop, and JS/Wasm embed and instantiate the raw Rust Wasm artifact through their own generated bridge. The Rust plugin does not dictate the application's ABI.

From the repository root:

```sh
./gradlew :examples:rust-native:jvmTest :examples:rust-native:linuxX64Test :examples:rust-native:jsNodeTest :examples:rust-native:wasmJsNodeTest
./gradlew :examples:rust-native:publishAllPublicationsToSmokeRepository
./gradlew -p smoke-consumer/rust-native test
```

For Android, use an installed Android NDK and run `:examples:rust-native:testAndroidHostTest` for the JVM host test plus the AAR packaging tasks. The host tests do not execute the Android binary.

The separate smoke consumer uses the repository-local Maven publication rather than a project dependency or direct Rust binary path. In another Gradle build, declare the local repository and ordinary multiplatform coordinates:

```kotlin
repositories {
    maven { url = uri("/path/to/ktlib/build/maven-repo") }
    mavenCentral()
}

dependencies {
    implementation("io.github.dxkbroom:rust-native:0.1.0-SNAPSHOT")
}
```

Then import the public Kotlin API:

```kotlin
import io.github.dxkbroom.rustfixture.checkedSquare

val square = checkedSquare(-12) // 144
val overflow = checkedSquare(Int.MAX_VALUE) // null
```

Gradle's variant metadata selects the JVM, Android, native or web artifact. The JVM smoke consumer tests native linking without any Rust compiler or source checkout of its own.
