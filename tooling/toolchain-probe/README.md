# Kotlin Toolchain feasibility probe

This directory is an isolated example, not a second build description of the
production libraries. It requires JetBrains Kotlin Toolchain 0.15.0 (Kotlin
2.5.0 by default). The standalone Amper-derived CLI is not kotlinc and does
not share the production Gradle configuration.

Install the official Toolchain CLI using the instructions at
https://kotlin-toolchain.org/latest/ and verify `kotlin --version` reports
0.15.0. Set `JAVA_HOME` to a JDK 17 and run in this directory:

```sh
kotlin test
```

This fixture uses the Toolchain's default Kotlin/JUnit test wiring. The
production Gradle build remains responsible for TestBalloon, compilation,
publication and semantic lint. TestBalloon's official 1.2.1 release reports
Kotlin 2.5.0 compatibility; its standalone compiler plugin also exists, but
the Toolchain-specific test discovery integration has not been verified.

Verification: the official isolated installer downloaded and installed
0.15.0 and its checked CLI runtime. A local `kotlin --version` succeeded.
The first `kotlin test` attempt could not retrieve Maven dependencies
(Java connection errors to Maven Central/JetBrains) and could not resolve
download.jetbrains.com for provisioning a JDK. The project has therefore
not been reported as passing tests. The explicit JDK 17 setting in this
example avoids the unnecessary JDK provision request on a normal network.
